"""Author the heavy ground terminal and orbital terminal in metres (Blender Z up)."""

import argparse
from collections import defaultdict
import json
import math
from pathlib import Path
import re
import struct
import sys
import zlib

import bpy
from mathutils import Vector


sys.path.insert(0, str(Path(__file__).resolve().parent))
from heavy_elevator_guide import (LANES, MAIN_BUNDLE_COLUMNS, RAIL_COLUMNS, RAIL_SPINE,
                                  RAIL_WEAR, RAIL_WEAR_SIZE, TRACTION_RIBBON)
from heavy_ground_blocks import volumes as ground_volumes


SCENE_NAME = "Heavy Space Elevator | Live"
ASSEMBLY = (-400.0, 0.0, 0.0)
COLORS = {
    "dark": ("graphite", "323a3f", .68, .39),
    "concrete": ("basalt_concrete", "686a61", .18, .86),
    "steel": ("laminated_steel", "596975", .74, .43),
    "primer": ("oxide_red_primer", "793e32", .45, .62),
    "shell": ("ivory_pressure_shell", "aaa79a", .32, .42),
    "silver": ("silvery_trim", "bcc5ca", .76, .31),
    "canopy": ("zinc_canopy", "5c6365", .33, .65),
    "canopy_panel": ("zinc_canopy_panel", "737976", .37, .58),
    "service_deck": ("structural_deck_skin", "68747c", .45, .62),
    "green": ("oxide_green", "4b6659", .53, .45),
    "yellow": ("warm_safety_yellow", "d1a043", .22, .42),
    "warm": ("amber_work_light", "ffb461", .05, .35),
    "cold": ("cold_channel_light", "a5dffa", .12, .28),
    "glass": ("blue_glazing", "294e66", .51, .19),
    "solar": ("photovoltaic", "365182", .62, .22),
}
BOX_FACES = [(0,3,2,1),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7),(4,5,6,7)]
APPROACH_SIDES = ("north", "east", "south", "west")
scene = None


def rgb(color):
    return tuple(int(color[i:i+2],16)/255 for i in (0,2,4))


def material(key):
    suffix, hex_code, metallic, roughness = COLORS[key]
    identifier = "HE | " + suffix
    mat = bpy.data.materials.get(identifier)
    if mat is not None:
        return mat
    mat = bpy.data.materials.new(identifier)
    srgb = rgb(hex_code)
    linear = tuple(v/12.92 if v <= .04045 else ((v+.055)/1.055)**2.4 for v in srgb)
    mat.diffuse_color = (*linear,1)
    mat.use_nodes = True
    node = next(n for n in mat.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
    node.inputs["Base Color"].default_value = (*linear,1)
    node.inputs["Metallic"].default_value = metallic
    node.inputs["Roughness"].default_value = roughness
    if key in {"cold","warm"}:
        node.inputs["Emission Color"].default_value = (*linear,1)
        node.inputs["Emission Strength"].default_value = 1.05
    mat["finish"] = key
    return mat


def collection(name, parent=None):
    if parent is None:
        parent = scene.collection
    group = bpy.data.collections.new(name)
    parent.children.link(group)
    return group


def clear_collection(name):
    group = scene.collection.children.get(name)
    if group is not None:
        for branch in [*group.children_recursive, group][::-1]:
            for obj in list(branch.objects):
                bpy.data.objects.remove(obj,do_unlink=True)
            bpy.data.collections.remove(branch)


def point(c,name,position,parent=None,role=None):
    item = bpy.data.objects.new(name,None)
    c.objects.link(item)
    item.parent = parent
    item.location = position
    item.empty_display_type = "PLAIN_AXES"
    item.empty_display_size = 1
    if role:
        item["role"] = role
    return item


def mesh(c,name,verts,faces,key,parent=None,position=(0,0,0),role="trim"):
    data = bpy.data.meshes.new(name)
    data.from_pydata(verts,[],faces)
    data.update()
    obj = bpy.data.objects.new(name,data)
    c.objects.link(obj)
    obj.parent = parent
    obj.location = position
    obj["role"] = role
    data.materials.append(material(key))
    return obj


def box(c,name,at,size,key,parent,role="trim"):
    if min(size) <= 0:
        raise ValueError((name, size))
    x,y,z = (s/2 for s in size)
    return mesh(c,name,[(-x,-y,-z),(x,-y,-z),(x,y,-z),(-x,y,-z),
                        (-x,-y,z),(x,-y,z),(x,y,z),(-x,y,z)],BOX_FACES,key,parent,at,role)


def panel(c,name,lo,hi,key,parent,role="trim"):
    return box(c,name,tuple((a+b)/2 for a,b in zip(lo,hi)),tuple(b-a for a,b in zip(lo,hi)),key,parent,role)


def girder(c,name,a,b,width,key,parent,thick=None):
    a,b = Vector(a),Vector(b)
    v = b-a
    o = box(c,name,(a+b)/2,(width,thick or width,v.length),key,parent)
    o.rotation_mode = "QUATERNION"
    o.rotation_quaternion = v.to_track_quat("Z","Y")
    return o


def side_point(side,t,r,z):
    # Mirror/rotate from the canonical north face. Local +Y points outward.
    return ((t,r,z),(r,-t,z),(-t,-r,z),(-r,t,z))[side]


def sidebox(c,name,side,t,r,z,w,d,h,key,parent,role="trim"):
    size = (w,d,h) if side%2 == 0 else (d,w,h)
    return box(c,name,side_point(side,t,r,z),size,key,parent,role)


def outline(radius,cut):
    q = radius-cut
    return [(q,radius),(-q,radius),(-radius,q),(-radius,-q),
            (-q,-radius),(q,-radius),(radius,-q),(radius,q)]


def facade(c,name,loops,j,key,parent,gate=None):
    k = (j+1)%8
    if gate is None or j%2 != 0:
        vertices = [v for loop in loops for v in (loop[j],loop[k])]
        faces = [(i,i+1,i+3,i+2) for i in range(0,len(vertices)-2,2)]
        mesh(c,name,vertices,faces,key,parent)
        return
    half,top=gate
    for i,(low,high) in enumerate(zip(loops,loops[1:])):
        if low[0][2] >= top:
            mesh(c,name,(low[j],low[k],high[k],high[j]),[(0,1,2,3)],key,parent)
            continue
        for side in (-1,1):
            a,b=low[j],low[k]
            d,e=high[j],high[k]
            lspan=Vector(b)-Vector(a)
            hspan=Vector(e)-Vector(d)
            f=.5+side*half/lspan.length
            g=.5+side*half/hspan.length
            pl=Vector(a)+lspan*f
            ph=Vector(d)+hspan*g
            verts=(a,pl,ph,d) if side<0 else (pl,b,e,ph)
            mesh(c,name+f" open side {side}",verts,[(0,1,2,3)],key,parent)


def loaf(c,name,levels,key,parent,cap=True,gate=None,top_key=None):
    """Build skinned chamfered contours while retaining each facade as a mesh."""
    loops = [[(x,y,z) for x,y in outline(r,cut)] for z,r,cut in levels]
    for j in range(8):
        facade(c,f"{name} facade {j+1}",loops,j,key,parent,gate)
    if cap:
        mesh(c,f"{name} top",loops[-1],[tuple(range(8))],top_key or key,parent)
        mesh(c,f"{name} underside",loops[0],[tuple(range(7,-1,-1))],key,parent)


def ring(c,name,levels,inner,key,parent,gate=None):
    """Outer chamfered surface and a straight 112 m aperture."""
    loaf(c,name,levels,key,parent,cap=False,gate=gate)
    # A 1e-3 m corner cut keeps the sector faces non-degenerate.
    inside = outline(inner,.001)
    for j in range(8):
        k = (j+1)%8
        for step in (0,-1):
            z,r,cut=levels[step]
            outer=outline(r,cut)
            vertices=[(*v,z) for v in (outer[j],outer[k],inside[k],inside[j])]
            face=(0,1,2,3) if step<0 else (3,2,1,0)
            mesh(c,f"{name} {'deck' if step<0 else 'bottom'} {j+1}",vertices,[face],key,parent)
        if gate is None:
            a,b=inside[j],inside[k]
            mesh(c,f"{name} inward wall {j+1}",
                 [(*a,levels[0][0]),(*a,levels[-1][0]),(*b,levels[-1][0]),(*b,levels[0][0])],[(0,1,2,3)],key,parent)
    if gate:
        # Inward faces have reversed winding and face the square inner court.
        for j in range(8):
            a,b=inside[j],inside[(j+1)%8]
            limit=gate[1]
            direct=(Vector(b)-Vector(a)).length
            for z0,z1 in [(levels[0][0],limit),(limit,levels[-1][0])]:
                f=.5-gate[0]/direct
                a1=(a[0]+(b[0]-a[0])*f,a[1]+(b[1]-a[1])*f)
                b1=(b[0]+(a[0]-b[0])*f,b[1]+(a[1]-b[1])*f)
                parts=((a,a1),(b1,b)) if j%2==0 and z0<limit else ((a,b),)
                for c0,c1 in parts:
                    mesh(c,f"{name} inward with door",
                         [(*c0,z0),(*c0,z1),(*c1,z1),(*c1,z0)],[(0,1,2,3)],key,parent)


def tiles(c,name,lo,hi,key,parent,step=32,role="grid_surface"):
    for x in range(lo[0],hi[0],step):
        for y in range(lo[1],hi[1],step):
            panel(c,name,(x,y,lo[2]),(min(x+step,hi[0]),min(y+step,hi[1]),hi[2]),key,parent,role)


def cylinder(c,name,a,b,r0,r1,key,parent,sides=16):
    """Tapered one-piece cylinder with its axis going from a toward b."""
    a,b = Vector(a),Vector(b)
    direction = b-a
    rot = direction.to_track_quat("Z","Y")
    verts = [tuple(rot @ Vector((r*math.cos(i*math.tau/sides),r*math.sin(i*math.tau/sides),z)))
             for z,r in ((0,r0),(direction.length,r1)) for i in range(sides)]
    faces = [(i,(i+1)%sides,(i+1)%sides+sides,i+sides) for i in range(sides)]
    faces.extend([tuple(range(sides-1,-1,-1)),tuple(range(sides,sides*2))])
    return mesh(c,name,verts,faces,key,parent,a)


def cable(c,name,a,b,r,key,parent):
    return cylinder(c,name,a,b,r,r,key,parent,10)


def recessed_face(c,name,side,t,r,bottom,w,h,parent,glass=False):
    """Window or access panel with face depth, metal shoulders and bolts."""
    sidebox(c,name+" surround",side,t,r,bottom+h/2,w+1.2,.75,h+1.1,"dark",parent)
    sidebox(c,name+" inset",side,t,r+.4,bottom+h/2,w,.23,h,"glass" if glass else "green",parent)
    for s in (-1,1):
        sidebox(c,name+" side flange",side,t+s*(w/2+.34),r+.53,bottom+h/2,.43,.82,h+.46,"silver",parent)
    for s in (-1,1):
        sidebox(c,name+" jamb marker",side,t+s*(w/2-.24),r+.55,bottom+h*.83,.18,.07,.65,"warm",parent)


def doorway(c,name,side,t,r,base,width,height,parent):
    for sign in (-1,1):
        sidebox(c,name+" post",side,t+sign*(width/2+.55),r,base+height/2,
                1.1,1.95,height,"dark",parent)
        sidebox(c,name+" lock",side,t+sign*(width/2+.48),r+1.025,base+height*.65,
                .42,.28,2,"yellow",parent)
    sidebox(c,name+" header",side,t,r,base+height+.58,width+2.2,1.95,1.16,"silver",parent)
    sidebox(c,name+" reading light",side,t,r+1.04,base+height+.59,width*.72,.10,.18,"cold",parent)


def grille(c,name,side,t,r,z,w,h,parent):
    sidebox(c,name+" housing",side,t,r,z,w,1.2,h,"dark",parent)
    for k in range(-2,3):
        sidebox(c,name+" louvers",side,t,r+.68,z+k*h*.15,w*.85,.48,.25,"steel",parent)


def grid(c,name,lo,hi,z,interval,parent):
    for x in range(lo[0],hi[0],interval):
        box(c,name,(x,(lo[1]+hi[1])/2,z),(.022,hi[1]-lo[1],.001),"dark",parent,"floor_inlay")
    for y in range(lo[1],hi[1],interval):
        box(c,name,((lo[0]+hi[0])/2,y,z),(hi[0]-lo[0],.022,.001),"dark",parent,"floor_inlay")


def zone(c,name,lo,hi,parent):
    obj = point(c,name,lo,parent,"buildable_volume")
    obj["bounds_min_m"] = lo
    obj["bounds_max_m"] = hi
    return obj


def lane_component(c, name, lane, local, size, finish, root):
    x, y, angle = lane
    u, v, h = local
    cosine, sine = math.cos(angle), math.sin(angle)
    obj = box(c, name, (x + cosine * u - sine * v, y + sine * u + cosine * v, h), size, finish, root)
    obj.rotation_euler.z = angle
    return obj


def tether_anchorage(c, root, orbital):
    # Structural load-transfer members run between the eight cabin envelopes.
    height_and_radius = ((6,57),(19,57)) if orbital else ((94,69.5),(142,61.5),(190,53.5))
    for h,radius in height_and_radius:
        crown = (h == height_and_radius[-1][0])
        for x in MAIN_BUNDLE_COLUMNS:
            for y in MAIN_BUNDLE_COLUMNS:
                box(c, "Tension bundle pressure sleeve", (x, y, h), (6.65, 6.65, 5.8), "dark", root)
                for z in (h - 2.58, h + 2.58):
                    box(c, "Tension sleeve end flange", (x, y, z), (7.45, 7.45, .75), "primer", root)
                sign_x, sign_y = math.copysign(1, x), math.copysign(1, y)
                outer = (sign_x * radius, sign_y * radius, h)
                girder(c, "Main diagonal tension transfer beam", (x * 1.28, y * 1.28, h), outer,
                       3.7 if crown else 2.3, "steel", root, 3.0)
                for inset in (-1.6, 1.6):
                    start = (x * 1.28 + inset, y * 1.28 - inset, h - 2)
                    end = (outer[0] + inset, outer[1] - inset, outer[2] - 2.8)
                    cable(c, "Static redundant tension feeder", start, end, .32, "primer", root)
        for side in range(4):
            r = 56 if orbital else radius
            inner = side_point(side, 0, 10.7, h)
            outer = side_point(side, 0, r, h)
            girder(c, "Between-lane structural crosshead", inner, outer, 2.7, "dark", root, 2.8)
            if crown or orbital:
                for t in (-1.9, 1.9):
                    cable(c, "Between-lane armored conduit", side_point(side,t,11,h-.8),
                          side_point(side,t,r,h-.8), .32,"silver",root)
                box(c, "Crosshead bolted terminal collar", outer, (4.6, 4.6, 4.5), "primer", root)
        for lane in LANES:
            # This structural saddle is behind the rail running faces and the bogie.
            lane_component(c,"Terminal guide backplate",lane,(0,-12.28,h),(13.65,2.53,1.8),"dark",root)
            for u in RAIL_COLUMNS:
                lane_component(c,"Split rail anchoring collar",lane,(u,-11.8,h),(2.48,2.1,2.65),"primer",root)
                lane_component(c,"Rail collar lock nut",lane,(u,-12.97,h),(1.32,.43,1.4),"silver",root)
    if orbital:
        # The repeated flight rails end at the datum. These rails form the actual
        # terminal half of the same joint through the equipment-ring guide bay.
        for x in MAIN_BUNDLE_COLUMNS:
            for y in MAIN_BUNDLE_COLUMNS:
                box(c,"Orbital tension bundle splice ferrule",(x,y,3.1),(5.49,5.49,6.2),"steel",root)
                box(c,"Tension bundle splice locking shoulder",(x,y,1.85),(6.15,6.15,1.15),"dark",root)
                box(c,"Inboard equipment-ring load mast",(x,y,31),(4.75,4.75,31.2),"dark",root)
                top = (math.copysign(13.5,x),math.copysign(13.5,y),46.75)
                girder(c,"Upper load-mast diagonal cap",(x,y,42.75),top,2.8,"steel",root)
        for lane in LANES:
            for u in RAIL_COLUMNS:
                lane_component(c,"Orbital fixed guide spine",lane,(u,RAIL_SPINE,14),(1.25,1.1,28),"dark",root)
                lane_component(c,"Orbital fixed wear strip",lane,(u,RAIL_WEAR,14),(*RAIL_WEAR_SIZE,28),"steel",root)
            lane_component(c,"Orbital traction bus splice",lane,(0,TRACTION_RIBBON,14),(.95,.90,28),"primer",root)
            lane_component(c,"Insulated station DC splice",lane,(-3.25,TRACTION_RIBBON,14),(.33,.38,28),"yellow",root)
            lane_component(c,"Signal fibre splice",lane,(3.25,TRACTION_RIBBON,14),(.33,.38,28),"green",root)
        for side in range(4):
            for t in (-40,-28,0,28,40):
                sidebox(c,"Equipment-ring compression pier",side,t,57.9,11.34,4.5,4.45,24.3,"dark",root)
                for z in (.65,11.0,22.95):
                    sidebox(c,"Pier bolted load shoe",side,t,57.9,z,6.15,5.95,1.48,"steel",root)
                for d in (-1,1):
                    sidebox(c,"Pier rolled web rib",side,t+d*1.73,55.44,11.25,.55,.68,17.0,"primer",root)
            for t in (-28,28):
                sidebox(c,"Berth interstitial service cassette",side,t,96.3,21.1,11.15,5.4,16.8,"steel",root)
                grille(c,"Recessed conditioning intake",side,t,98.8,24.12,7.25,4.6,root)
                sidebox(c,"Cassette end cap",side,t,96.3,29.64,12.5,6.22,.82,"dark",root)
        for x in (-57,57):
            for y in (-57,57):
                box(c,"Diagonal crosshead lower bearing pier",(x,y,11.0),(6.2,6.2,24.9),"dark",root)
                box(c,"Bearing pier foot",(x,y,-.84),(7.6,7.6,1.8),"primer",root)
                box(c,"Bearing pier crown",(x,y,22.18),(7.6,7.6,1.82),"steel",root)


def canopy_details(c, root):
    for x in range(-54,55,12):
        for y in range(-54,55,12):
            # Leave the rounded edge clear around the segmented roof plates.
            if abs(x)+abs(y)>102:
                continue
            finish = "canopy" if (x-y)%36 == 0 else "canopy_panel"
            box(c,"Bolted zinc roof cassette",(x,y,74.17),(11.62,11.62,.32),finish,root)
    for side in range(4):
        for t in (-32,32):
            sidebox(c,"Recessed roof service hatch",side,t,44,74.47,6.2,4.35,.65,"dark",root)
            for offset in (-1.2,-.4,.4,1.2):
                sidebox(c,"Hatch ventilation rib",side,t+offset,44,74.83,.33,3.48,.21,"steel",root)
        sidebox(c,"Roof outer gutter",side,0,61.65,74.25,102,1.07,.46,"steel",root)
        for t in (-46,-22,22,46):
            sidebox(c,"Shoulder cable cover",side,t,87.6,46.43,17.4,2.25,.65,"steel",root)
            for offset in (-7.6,7.6):
                sidebox(c,"Shoulder cable cover latch",side,t+offset,87.6,46.82,.3,2.43,.24,"primer",root)


def orbital():
    clear_collection("HE_Orbit")
    top = collection("HE_Orbit")
    marker = collection("HE_Orbit_Anchors",top)
    root = point(top,"Heavy Orbital Datum",(0,0,0),role="terminal_datum")
    root["axis"] = "x lateral / y plan north / z altitude"
    l1=collection("HE_O1_Mechanical_Ring",top)
    l2=collection("HE_O2_Pressure_Ring",top)
    l3=collection("HE_O3_Grand_Hall",top)
    l4=collection("HE_O4_Counterweight",top)
    hull=collection("HE_O3_Roof_Cutaway",top)
    limbs=collection("HE_O_Outer_Spines",top)
    berths=collection("HE_O_Berthing_Bridges",top)
    roof2=collection("HE_O2_Roof_Cutaway",top)
    anchorage=collection("HE_O1_Tether_Anchorage",top)
    tether_anchorage(anchorage,root,True)
    ring(l1,"L1 equipment mantle",[(0,76,12),(2,80,12),(15,80,12),(18,76,12)],56,"dark",root)
    ring(l1,"L1 steel service band",[(2.5,80.35,12),(4,80.35,12)],56.1,"steel",root)
    ring(l1,"L1 rim retaining rail",[(15.15,79.9,12),(16.05,79.9,12)],56.1,"silver",root)
    for side,name in enumerate(APPROACH_SIDES):
        for t in (-54,-42,-30,-18,18,30,42,54):
            recessed_face(l1,f"L1 {name} equipment",side,t,80.16,6.2,8,5,root)
            for z in (2.28,16.5):
                sidebox(l1,"Seal break at panel line",side,t+5.7,79.75,z,.38,1.07,2.2,"primer",root)
        for t in (-44,-26,26,44):
            girder(limbs,"Ring support lattice",side_point(side,t,75,15),
                   side_point(side,t+8,94,25),1.34,"primer",root)
        for t in (-49,-25,-13,13,25,49):
            sidebox(l1,"Inward linear guides",side,t,56.2,8.75,1.12,2.4,11.5,"steel",root)
            sidebox(l1,"Inward amber register",side,t,54.96,7.25,.67,.11,2.8,"warm",root)

    # Keep the floor and ceiling in the editable scene to show the block envelope.
    for q,(x0,y0,x1,y1) in enumerate([
            (-78,56,78,96),(-78,-96,78,-56),(56,-56,96,56),(-96,-56,-56,56),
            (78,56,96,78),(78,-78,96,-56),(-96,56,-78,78),(-96,-78,-78,-56)]):
        tiles(l2,f"L2 flat deck {q}",(x0,y0,24),(x1,y1,26),"steel",root)
        tiles(roof2,f"L2 pressure roof {q}",(x0,y0,44),(x1,y1,46),"shell",root)
        grid(l2,"L2 construction grid",(x0,y0),(x1,y1),26.003,8,root)
    # GT blocks form the roof and its exposed edge. Keep only diagonal trim.
    shoulder = [[(x,y,z) for x,y in outline(96.125,16)] for z in (44,45.875)]
    for j in (1,3,5,7):
        facade(roof2,"L2 diagonal shoulder trim",shoulder,j,"service_deck",root)
    ring(l2,"L2 lower bevel",[(24,94,17),(26,96,16)],56,"shell",root)
    for side,name in enumerate(APPROACH_SIDES):
        # Interior inner wall leaves the mechanical well X/Y=[-56,56].
        sidebox(l2,"L2 inner wall",side,0,57.5,35,112,3,18,"shell",root,"grid_surface")
        for t in range(-48,52,12):
            sidebox(l2,"Inner coupler guard",side,t,55.38,35,1.9,1.22,17,"steel",root)
            sidebox(l2,"Inner coupler grille",side,t+3.14,55.76,35,2.34,.53,3.26,"green",root)

        # Three recessed module sockets, each 10 by 8 m, leave clear breaks.
        for a,b in [(-78,-61.0625),(-50.9375,-5.0625),(5.0625,50.9375),(61.0625,78)]:
            sidebox(l2,f"L2 {name} external pressure wall",side,(a+b)/2,94.5,35,b-a,3,18,"shell",root,"grid_surface")
        for t in (-56,0,56):
            sidebox(l2,"L2 module aperture lintel",side,t,94.5,39,10,3,10,"shell",root,"grid_surface")
            doorway(l2,f"Module berth {name} {t}",side,t,96,26,10.125,8.125,root)
            a=point(marker,f"HE bay_{name}_{t:+d}",side_point(side,t,96,26),root,"module_berth")
            a["orientation_in_degrees"]=(-0,-90,180,90)[side]
            a["door_m"]=(10,8)
            sidebox(l2,"Module approach sill",side,t,97.49,25.1875,11.8,3,1.5,"steel",root)
        for t in (-70,-44,-28,-13,13,28,44,70):
            recessed_face(l2,"L2 pressure window",side,t,96.08,33,7.4,6,root,glass=True)
            sidebox(l2,"Upper strip light",side,t,96.53,43.12,7.5,.1,.16,"cold",root)
        for t in (-76,-38,38,76):
            sidebox(l2,"L2 wall rib",side,t,96.42,35,1.05,.85,18,"steel",root)
        for t in (-71,71):
            sidebox(l2,"L2 corner buttress lead-in",side,t,87.0,35,12,1.35,18,"steel",root)
        for t in (-47,-21,21,47):
            sidebox(l2,"L2 modular room partition",side,t,80,34,1,26,16,"shell",root,"grid_surface")
        for t in (-59,-34,0,34,59):
            frame=point(marker,"L2 interior Hatch sample",side_point(side,t,59,31),root,"hatch_reference")
            frame["mount"] = "one_metre_grid / structural inner ring"
        for t in (-34,0,34):
            # Segment sizes are symmetric. The exterior corner parts are
            # handled by a separate service shoulder.
            # The central room ends at the external lift trunk. Its 10 m
            # through-passage extends separately into the module bay.
            back=80 if t==0 else 93
            p,q=sorted([side_point(side,t-10,68,26),side_point(side,t+10,back,44)])
            lo=(min(p[0],q[0]),min(p[1],q[1]),26)
            hi=(max(p[0],q[0]),max(p[1],q[1]),44)
            zone(marker,f"L2 {name} build room {t:+d}",lo,hi,root)
        # Integer pressure-wall return around each 15 m clipped corner.
        for sign in (-1,1):
            sidebox(l2,"L2 right-angle corner pressure return",side,sign*79.5,86.99,35,3,18,18,"shell",root,"grid_surface")
    for x in (-84,84):
        for y in (-84,84):
            sleeve=point(marker,"HE external spine footing",(x,y,46),root,"spire_footing")
            girder(limbs,"Vertical outer pressure bypass",(x,y,42),(x,y,80),4.5,"dark",root)
            girder(limbs,"L4 diagonal compression transfer",(x,y,80),(x*.35,y*.35,117),3.85,"primer",root)
            girder(limbs,"L4 independent side stabilizer",(x,y*.92,77),(x*.37,y*.35,118),1.47,"steel",root)
            for shift in (-1,1):
                cable(limbs,"Braided bypass power feeder",(x+shift*1.2,y,46),(x+shift*1.2,y,80),.56,"steel",root)
                cable(limbs,"Converging drive feeder",(x+shift*1.2,y,80),(x*.35+shift*.9,y*.35,117),.53,"silver",root)
            for z in (45,57,69,78):
                box(limbs,"Spine expansion brace",(x,y,z),(6,6,1.03),"silver",root)

    # L3 has a 128 x 128 x 16 m empty build volume above its continuous deck.
    tiles(l3,"L3 grand hall deck",(-64,-64,46),(64,64,49),"steel",root)
    grid(l3,"L3 build grid",(-64,-64),(64,64),49.004,8,root)
    ring(l3,"L3 chamfered base",[(46,76,18),(48,80,24),(49,80,24)],64,"dark",root)
    ring(hull,"L3 outer pressure skin",[(49,80,24),(57,80,24),(65,78,24),(69,74,20)],67,"shell",root,gate=(5,57))
    tiles(hull,"L3 removable ceiling",(-64,-64,65),(64,64,68),"shell",root)
    for x0,y0,x1,y1 in ((-67,-67,67,-64),(-67,64,67,67),(-67,-64,-64,64),(64,-64,67,64)):
        tiles(hull,"L3 external ceiling rim",(x0,y0,65),(x1,y1,68),"shell",root)
    loaf(hull,"L3 ventilated canopy",[(68,74,20),(71,69,13),(74,64,9)],"shell",root,top_key="canopy")
    canopy_details(hull,root)
    zone(marker,"HE L3 Grand Hall Build Volume",(-64,-64,49),(64,64,65),root)
    for side,name in enumerate(APPROACH_SIDES):
        for a,b in [(-64,-5),(5,64)]:
            sidebox(l3,"L3 straight inside pressure wall",side,(a+b)/2,65.5,57,b-a,3,16,"shell",root,"grid_surface")
        sidebox(l3,"L3 structural header",side,0,65.5,61,10,3,8,"shell",root,"grid_surface")
        doorway(l3,"L3 main traffic core",side,0,65.15,49.0625,10.125,8.125,root)
        a=point(marker,f"HE L3 foyer {name}",side_point(side,0,64,49),root,"hall_access")
        a["clear_span_m"] = (10,8)
        for t in (-46,-33,-20,20,33,46):
            recessed_face(hull,"L3 canopy window",side,t,80.02,53.5,10,9,root,glass=True)
            sidebox(hull,"Vertical window mullion",side,t+6.33,79.85,59.2,.9,1.25,13.1,"steel",root)
        for t in (-49,-31,31,49):
            sidebox(hull,"L3 upper rib fin",side,t,72.72,67.3,1.3,1.95,5.8,"primer",root)
        # L3 upper bridge is separate from the lobby dome for interior views.
        sidebox(berths,"L3 traffic bridge deck",side,0,79.35,48.6375,9.875,30.7,.60,"steel",root)
        sidebox(berths,"L3 bridge lintel",side,0,85.7,57.64,12,13.3,1.28,"shell",root)
        for t in (-5.7,5.7):
            sidebox(berths,"L3 bridge protective cheek",side,t,85.7,52.96,1.3,13.3,7.9,"dark",root)
        # L2 ring can be entered from the same external traffic core.
        sidebox(berths,"Vertical traffic core pressure spine",side,-6.8,86.0,17,3.4,10.4,60,"steel",root)
        sidebox(berths,"Vertical traffic core secondary spine",side,6.8,86.0,17,3.4,10.4,60,"steel",root)
        for z in (-11,7,25,46):
            for t in (-6.8,6.8):
                sidebox(berths,"Elevator lateral brace light",side,t,91.24,z,2.9,.11,.28,"cold",root)
        for t in (-17,17):
            doorway(berths,"Orbital berth nose",side,t,50,-12,6,5,root)
            sidebox(berths,"Suspended berth deck",side,t,66.5,-12.75,8,33,1.5,"steel",root,"grid_surface")
            for flip in (-1,1):
                sidebox(berths,"Suspended berth railing",side,t+flip*3.83,66.5,-11.1,.22,33,.24,"yellow",root)
                for r in (53,61,69,77):
                    sidebox(berths,"Bridge handrail support",side,t+flip*3.8,r,-11.53,.30,.33,.98,"dark",root)
                sidebox(berths,"Berth suspension jaw",side,t+flip*10.5,54,-4.35,1.0,1.9,20.7,"primer",root)
                for k in (-1,1):
                    girder(berths,"Jaws to L1 attachment",side_point(side,t+flip*10.5,52,-8),
                           side_point(side,t+flip*10.5,66,7+k*2),.83,"steel",root)
        sidebox(berths,"Shared lateral suspended bridge",side,0,85,-12.75,44,8,1.5,"steel",root,"grid_surface")
    for j,(x,y,_) in enumerate(LANES,1):
        obj=point(marker,f"HE Orbit Pod {j:02}",(x,y,-14),root,"pod_bottom_datum")
        obj["door_normal"] = (0,1,0) if y==41 else (1,0,0) if x==41 else (0,-1,0) if y==-41 else (-1,0,0)
        obj["door_z_m"]=-12
        obj["protected_width_m"]=20
    point(marker,"HE Orbit Cable Datum",(0,0,0),root,"tether_axis")
    # The load travels under the hall, outside the buildable corridor.
    for x in (-84,84):
        for y in (-84,84):
            girder(limbs,"Under-hall transfer arm",(x*.16,y*.16,46.75),(x,y,46.75),4,"steel",root)
    for r in (-9,-3,3,9):
        for y in (-9,9):
            cable(limbs,"Visible core braid",(r,y,0),(r,y,45),.76,"steel",root)
            cable(limbs,"Core dark jacket",(y,r,0),(y,r,44),.43,"dark",root)
            cable(limbs,"Orbital underslung braid",(r,y,-24),(r,y,0),.76,"steel",root)
            cable(limbs,"Orbital underslung jacket",(y,r,-22),(y,r,0),.43,"dark",root)
    for z in (13,31,43):
        ring(limbs,"Shared core tension clamp",[(z,13,2),(z+.75,13,2)],10.75,"yellow",root)
    for z in (-21,-5):
        ring(limbs,"Orbital underslung clamp",[(z,13,2),(z+.75,13,2)],10.75,"yellow",root)

    loaf(l4,"L4 layered counterweight",[(114,33,13),(117,40,15),(121,44,18),
        (130,44,18),(135,40,17),(141,37,15),(146,30,13)],"dark",root)
    loaf(l4,"L4 upper casing band",[(130.25,44.3,18),(131.65,44.1,18)],"primer",root,cap=False)
    loft=collection("HE_O4_Solar_Radiator_RCS",l4)
    for side,name in enumerate(APPROACH_SIDES):
        for t in (-20,-14,14,20):
            recessed_face(l4,"Counterweight diagnostic cassette",side,t,44.12,122,4.3,6,root)
        for t in (-27,27):
            origin=side_point(side,t,37.5,132)
            cylinder(loft,"Reaction control pod body",origin,side_point(side,t,44.2,132),2.8,2.45,"silver",root)
            for z in (128.4,135.6):
                cylinder(loft,"RCS fixed nozzle",side_point(side,t,43,z),side_point(side,t,48.5,z),
                         1.05,2.2,"dark",root)
                cylinder(loft,"RCS heat lip",side_point(side,t,48.42,z),side_point(side,t,48.81,z),
                         2.22,2.22,"primer",root)
        if side not in (1,3):
            for t in (-13,13):
                sidebox(loft,"Independent flat radiator",side,t,48,134,19,19,.44,"steel",root)
                for u in (-7,-3.5,0,3.5,7):
                    sidebox(loft,"Radiator coated plate spine",side,t+u,48,134.27,2.8,16.5,.15,"shell",root)
        else:
            sidebox(loft,"Solar boom",side,0,92.1,137,3.0,103.8,3.8,"silver",root)
            for r in (48,72,96,120,141):
                sidebox(loft,"Deployable solar frame",side,0,r,137,25,1.02,1.03,"dark",root)
            for t in (-9,-3,3,9):
                for r in range(56,140,7):
                    sidebox(loft,"Photovoltaic glass tile",side,t,r,137.75,5.5,6.65,.125,"solar",root)
    for x in (-113,113):
        cable(loft,"Auxiliary rigid solar feather",(x,-14,136),(x,14,136),.29,"dark",root)
    for x in (-29,29):
        for y in (-29,29):
            cylinder(l4,"Counter-thrust nozzle", (x,y,117),(x*1.14,y*1.14,110),2.8,5.1,"dark",root)
    point(marker,"HE Orbit Upper Tether Anchor",(0,0,146),root,"counterweight_anchor")
    # L2 and L3 removable skins stay modeled. Keep roof geometry visible to
    # raster renders unless it is deliberately toggled off.
    root["roof_collections"]="HE_O2_Roof_Cutaway / HE_O3_Roof_Cutaway"


def ground():
    clear_collection("HE_Ground")
    top=collection("HE_Ground")
    root=point(top,"Heavy Ground Datum",ASSEMBLY,role="terminal_datum")
    anchors=collection("HE_Ground_Anchors",top)
    base=collection("HE_G0_224_Foundation",top)
    main=collection("HE_G1_200_Plaza",top)
    power=collection("HE_G2_176_Power_Wells",top)
    gates=collection("HE_G3_160_Pod_Berths",top)
    steelwork=collection("HE_G4_144_128_112_Girders",top)
    anchorage=collection("HE_G5_Tether_Anchorage",top)
    masonry=collection("HE_Ground_GT_Structure",top)
    finishes={"steel":"steel","reinforced":"dark","deck":"service_deck"}
    for volume in ground_volumes():
        lo,hi=(tuple(point[i] for i in (0,2,1)) for point in (volume["min"],volume["max"]))
        panel(masonry,volume["name"],lo,hi,finishes[volume["material"]],root,"native_structure")
    tether_anchorage(anchorage,root,False)
    for side,name in enumerate(APPROACH_SIDES):
        for t in range(-100,110,16):
            sidebox(base,"Foundation fender lug",side,t,110.125,-5,12,4,7,"concrete",root)
        sidebox(main,"Entry apron contract strip",side,0,97.7,.085,31.8,27,.04,"primer",root)
        sidebox(main,"Inspection walkway stripe",side,0,108.75,.085,174,.34,.06,"yellow",root)
        service=point(anchors,f"HE Ground service {name}",side_point(side,0,112,0),root,"ground_32x30_service")
        service["clear_plan_m"]=(32,30)
        doorway(main,"Freight loading hall mouth",side,0,83,0,18,10,root)
        for t in (-89,-72,-55,-38,38,55,72,89):
            # Open center routes remain on the ground plane.
            recessed_face(main,"Deep cargo hatch",side,t,100.32,5.0,13,4.2,root)
            sidebox(main,"Freight hall continuous canopy",side,t,96.25,11.28,16.7,8,1.45,"steel",root)
            sidebox(main,"Flagship outward eave light",side,t,99.8,11.01,13,.14,.20,"warm",root)
        for t in (-59,-25,25,59):
            girder(power,"Thick outward skirt",side_point(side,t,88,12),
                   side_point(side,t,83,27.7),3.84,"concrete",root)
            grille(power,"Heat rejection intake",side,t,88.52,17,12.4,6.3,root)
        for t in (-17,17):
            doorway(gates,"Ground pod lock mouth",side,t,50,32,6,5,root)
            for flip in (-1,1):
                sidebox(gates,"Ground lock outside cased rail",side,t+flip*10.7,43.5,43.0,
                        1.2,2.65,24.8,"dark",root)
                girder(gates,"Ground lock overhead strut",side_point(side,t+flip*10.7,49,54),
                       side_point(side,t+flip*10.7,65,56),1.25,"primer",root)
        sidebox(gates,"Berth hall exterior crest",side,0,79.5,54.8,158,1,2.3,"dark",root)
        for t in (-64,-44,-24,24,44,64):
            sidebox(gates,"Top berthing gallery casement",side,t,79.33,47,19,1.35,10.7,"shell",root)
            recessed_face(gates,"Observation gallery glazing",side,t,80.0,43,14,7.6,root,glass=True)
    for x in (-58,58):
        for y in (-58,58):
            point(anchors,"HE Ground Drive Position",(x,y,8),root,"drive_well_bottom")
            for sign in (-1,1):
                box(power,"Machine well long inspection wall",(x+sign*16.45,y,13.95),(.9,32,11.9),"concrete",root)
                box(power,"Machine plinth lantern",(x+sign*16.94,y,18.1),(.17,22,.20),"warm",root)
    for x in (-104,104):
        for y in (-104,104):
            box(base,"Anchor plate cut-in",(x,y,7.39),(10.5,10.5,.97),"primer",root)
            for offset in (-2.25,0,2.25):
                swing=(math.copysign(1,x),math.copysign(1,y))
                cable(steelwork,"Four-corner tower stay",(x+offset,y,7.88),(swing[0]*53.1,swing[1]*53.1,153+offset),.32,"silver",root)
    for j,(x,y,_) in enumerate(LANES,1):
        obj=point(anchors,f"HE Ground Pod {j:02}",(x,y,30),root,"pod_bottom_datum")
        obj["protected_width_m"]=20
        obj["door_z_m"]=32
    point(anchors,"HE Ground Cable Datum",(0,0,192),root,"tether_axis")
    for sx in (-1,1):
        for sy in (-1,1):
            x,y=sx*69.5,sy*69.5
            for join,lower in ((96,72),(144,64)):
                # Each smaller bay changes column position by eight metres per axis.
                girder(steelwork,"Tier load transfer strut",(sx*(lower-2.5),sy*(lower-2.5),join-3),
                       (sx*(lower-10.5),sy*(lower-10.5),join+3),4.8,"steel",root)
    for z0,z1,r in [(56,96,72),(96,144,64),(144,192,56)]:
        for sx in (-1,1):
            for sy in (-1,1):
                x,y=sx*(r-2.5),sy*(r-2.5)
                box(steelwork,"Tower compression column",(x,y,(z0+z1)/2),(4.8,4.8,z1-z0),"steel",root)
                for h in (z0+1,z1-1):
                    box(steelwork,"Heavy moment connector",(x,y,h),(5.0,5.0,2),"primer",root)
        for side in range(4):
            for h in (z0+2,z1-2):
                sidebox(steelwork,"Tower band beam",side,0,r-2.5,h,2*r-2.7,3.8,2.16,"silver",root)
            for a in (-1,1):
                girder(steelwork,"Tower outward X diagonal",side_point(side,a*(r-4),r-2.5,z0+1.05),
                       side_point(side,-a*(r-4),r-2.5,z1-1.05),2.12,"primer",root)
            for t in (-r*.7,r*.7):
                sidebox(steelwork,"Tower maintenance suspension rail",side,t,r-2.17,(z0+z1)/2,
                        1.2,1.85,z1-z0-3,"steel",root)
                sidebox(steelwork,"Tower maintenance cabin casing",side,t,r-2.1,(z0+z1)/2,
                        8,4.2,5,"dark",root)
                sidebox(steelwork,"Tower maintenance status strip",side,t,r+.05,(z0+z1)/2+1,
                        6,.08,.18,"cold",root)
    for z in (60,76,92,108,124,140,156,172,188):
        ring(steelwork,"Ground tension collar",[(z,13,2),(z+.75,13,2)],10.75,"yellow",root)
    root["footprint_layers_m"]=(224,200,176,160,144,128,112)


def view(target,distance):
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type != "VIEW_3D":
                continue
            s=area.spaces.active
            s.clip_end=6000
            s.overlay.show_floor=False
            s.overlay.show_axis_x=False
            s.overlay.show_axis_y=False
            s.overlay.show_cursor=False
            s.overlay.show_extras=False
            s.overlay.show_relationship_lines=False
            s.shading.type="SOLID"
            s.shading.color_type="MATERIAL"
            s.shading.show_cavity=True
            s.shading.cavity_type="BOTH"
            s.region_3d.view_location=target
            s.region_3d.view_distance=distance
            s.region_3d.view_perspective="ORTHO"
            s.region_3d.view_rotation=Vector((.66,.87,-.59)).to_track_quat("-Z","Y")


def build(stage="all",output=None):
    global scene
    scene=bpy.data.scenes.get(SCENE_NAME) or bpy.data.scenes.new(SCENE_NAME)
    bpy.context.window.scene=scene
    scene.unit_settings.system="METRIC"
    scene.unit_settings.length_unit="METERS"
    scene.unit_settings.scale_length=1
    clear_collection("HE_Blockout_Live")
    if stage in ("orbit","all"):
        orbital()
        view((0,0,72),551)
    if stage in ("ground","all"):
        ground()
        view((-400,0,85),520)
    if stage=="all":
        view((0,0,72),551)
    if output:
        bpy.ops.wm.save_as_mainfile(filepath=str(Path(output).resolve()),compress=True)
    print(f"{scene.name} | {stage} | {len(scene.objects)} objects")


def assemble(library, output):
    """Place independently authored cars, machinery and cable sections."""
    build()
    clear_collection("HE_Assembled")
    combo=collection("HE_Assembled")
    groups={
        "vehicles":collection("HE_Pods_And_Drives",combo),
        "industry":collection("HE_Orbital_Industrial_Modules",combo),
        "cable":collection("HE_Cable_Segments",combo),
        "samples":collection("HE_Four_Drive_Upgrade_Samples",combo),
    }
    required=[
        "Cable_32m","Pod_Passenger","Pod_Cargo",
        "Drive_I","Drive_II","Drive_III","Drive_IV",
        "Module_Assembly","Module_Extraction","Module_Mining",
    ]
    names={key:"SE_Heavy_"+key for key in required}
    model={}
    missing=[key for key, name in names.items() if bpy.data.collections.get(name) is None]
    if missing:
        with bpy.data.libraries.load(str(library),link=False) as (available,load):
            absent=set(names[key] for key in missing)-set(available.collections)
            if absent:
                raise ValueError(f"Transport library is missing {sorted(absent)}")
            load.collections=[names[key] for key in missing]
        model.update(zip(missing,load.collections))
    model.update((key,bpy.data.collections[names[key]]) for key in names if key not in model)
    def place(section,name,model_id,x,y,z,angle=0):
        obj=point(groups[section],name,(x,y,z),role="assembled_asset")
        obj.instance_type="COLLECTION"
        obj.instance_collection=model[model_id]
        obj.rotation_euler.z=math.radians(angle)
        return obj
    for i,(x,y,yaw) in enumerate(LANES,1):
        angle=math.degrees(yaw)
        model_id="Pod_Passenger" if i%2==1 else "Pod_Cargo"
        place("vehicles",f"HE ground cabin #{i:02}",model_id,ASSEMBLY[0]+x,y,30,angle)
        place("vehicles",f"HE orbital cabin #{i:02}",model_id,x,y,-14,angle)
    for i,(x,y) in enumerate(((58,58),(-58,58),(-58,-58),(58,-58)),1):
        place("vehicles",f"HE ground drive well #{i}","Drive_IV",ASSEMBLY[0]+x,y,8,(i-1)*90)
    place("industry","HE connected assembly bay","Module_Assembly",0,96,24,0)
    place("industry","HE connected extraction bay","Module_Extraction",96,0,24,-90)
    place("industry","HE connected mining bay","Module_Mining",-96,0,24,90)
    for i,z in enumerate(range(30,223,32),1):
        place("cable",f"HE ground standard span #{i}","Cable_32m",ASSEMBLY[0],0,z)
    place("cable","HE orbital lower standard span","Cable_32m",0,0,-46)
    place("cable","HE orbital final guide section","Cable_32m",0,0,-14).scale.z = 14 / 32
    for i,mark in enumerate(("I","II","III","IV")):
        place("samples",f"HE drive upgrade sample {mark}","Drive_"+mark,-477+51*i,165,0)
    groups["samples"].hide_render=True
    groups["samples"].hide_viewport=True
    groups["industry"].hide_render=True
    groups["industry"].hide_viewport=True
    view((0,0,57),645)
    bpy.ops.wm.save_as_mainfile(filepath=str(Path(output).resolve()),compress=True)
    print(f"Assembled {len(combo.all_objects)} model instances")


def uv_project(v, normal):
    axis=max(range(3),key=lambda i:abs(normal[i]))
    u,w=((2,1),(0,2),(0,1))[axis]
    return v[u]/8, v[w]/8


def id_name(name):
    return re.sub(r"[^a-z0-9_.-]+","_",name.lower()).strip("_")


def game_coordinates(v):
    # The engineering diagrams identify north/south with Blender +Y/-Y.
    # Map to the same signed Minecraft Z and reverse triangles for reflection.
    return (v[0],v[2],v[1])


def texture_bytes(color):
    """Small tileable texture whose subtle milling is visible close up."""
    base=tuple(int(ch*255+.5) for ch in rgb(color))
    rows=[]
    for y in range(64):
        row=bytearray([0])
        for x in range(64):
            mod=((x*13+y*17+(x*y)%31)%11)-5
            mod+=int(1.5*math.sin((x-y)*math.tau/32.0))
            row.extend(min(255,max(0,v+mod)) for v in base)
        rows.append(row)
    def chunk(tag,data):
        return struct.pack(">I",len(data))+tag+data+struct.pack(">I",zlib.crc32(tag+data))
    return (b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",64,64,8,2,0,0,0))
            +chunk(b"IDAT",zlib.compress(b"".join(rows),9))+chunk(b"IEND",b""))


def offset_visual_surfaces(name, positions):
    # Physical plates and walls remain on the Minecraft grid. Separate their
    # visible finishes from both the block faces and neighbouring mesh layers.
    step = 1 / 16
    elevations = (
        ("L2 lower bevel", {24: 2 * step, 26: -2 * step}),
        ("L3 chamfered base", {49: -step}),
    )
    for prefix, planes in elevations:
        if name.startswith(prefix):
            for position in positions:
                for height, adjustment in planes.items():
                    if abs(position.y - height) < 1e-5:
                        position.y += adjustment
                        break
            return
    if name.startswith("L2 module aperture lintel") or "external pressure wall" in name:
        radii = {93: step, 96: step}
    else:
        return
    for position in positions:
        axis = 0 if abs(position.x) > abs(position.z) else 2
        coordinate = position[axis]
        adjustment = radii.get(abs(coordinate), 0)
        position[axis] += adjustment if coordinate > 0 else -adjustment


def world_mesh(obj,offset):
    matrix=obj.matrix_world
    positions=[Vector(game_coordinates(matrix @ v.co - offset)) for v in obj.data.vertices]
    offset_visual_surfaces(obj.name, positions)
    obj.data.calc_loop_triangles()
    triangles=[tuple(reversed(tri.vertices)) for tri in obj.data.loop_triangles]
    return positions,triangles


def write_sector(path, objects, centre, offset):
    bounds_lo=[float("inf")]*3
    bounds_hi=[float("-inf")]*3
    cursor=1
    nfaces=0
    with path.open("w",encoding="ascii",newline="\n") as out:
        out.write("mtllib heavy_stations.mtl\n")
        for obj in objects:
            data,triangles=world_mesh(obj,offset)
            finish=obj.data.materials[0]["finish"]
            out.write(f"o {id_name(obj.name)}\nusemtl {COLORS[finish][0]}\n")
            for a in data:
                for i in range(3):
                    bounds_lo[i]=min(bounds_lo[i],a[i])
                    bounds_hi[i]=max(bounds_hi[i],a[i])
            for indices in triangles:
                points=[data[i] for i in indices]
                normal=(points[1]-points[0]).cross(points[2]-points[0])
                if normal.length_squared < 1e-12:
                    continue
                normal.normalize()
                for point in points:
                    local=point-centre
                    u,v=uv_project(point,normal)
                    out.write("v %.5f %.5f %.5f\nvt %.5f %.5f\nvn %.6f %.6f %.6f\n"
                              % (*local,u,v,*normal))
                out.write("f "+" ".join(f"{i}/{i}/{i}" for i in range(cursor,cursor+3))+"\n")
                nfaces+=1
                cursor+=3
    return {"min":bounds_lo,"max":bounds_hi,"triangles":nfaces}


def export_sections(output):
    """Export sorted sector-local OBJ meshes, shared materials and a game-space manifest."""
    output=Path(output).resolve()
    output.mkdir(parents=True,exist_ok=True)
    (output/"palette").mkdir(exist_ok=True)
    scene=bpy.data.scenes.get(SCENE_NAME)
    if scene is None:
        raise ValueError("Open the heavy station project before exporting its assets")
    bpy.context.window.scene=scene
    bpy.context.view_layer.update()
    sections=[]
    markers=[]
    mtl=[]
    for suffix,hex_code,metallic,roughness in COLORS.values():
        mtl.extend([f"newmtl {suffix}","Kd 1 1 1",f"Ks {metallic:.3f} {metallic:.3f} {metallic:.3f}",
                    f"Ns {(1-roughness)*100:.2f}","d 1",f"map_Kd palette/{suffix}.png",""])
        if suffix in {"amber_work_light", "cold_channel_light"}:
            mtl.extend(("Ke 0.65 0.65 0.65",f"map_Ke palette/{suffix}.png",""))
        (output/"palette"/(suffix+".png")).write_bytes(texture_bytes(hex_code))
    (output/"heavy_stations.mtl").write_text("\n".join(mtl),encoding="ascii")
    for terminal,offset in [("HE_Ground",ASSEMBLY),("HE_Orbit",(0,0,0))]:
        root=scene.collection.children.get(terminal)
        if root is None:
            continue
        offset=Vector(offset)
        for branch in [root,*root.children_recursive]:
            groups=defaultdict(list)
            for obj in branch.objects:
                if obj.type=="EMPTY" and obj.get("role") not in {None,"terminal_datum"}:
                    mark={"id":obj.name,"terminal":terminal,"role":obj["role"],
                          "position":game_coordinates(obj.matrix_world.translation-offset)}
                    for key in ("door_normal","bounds_min_m","bounds_max_m"):
                        if key in obj:
                            mark[key]=game_coordinates(obj[key])
                    for key in ("door_z_m","door_m","orientation_in_degrees","protected_width_m"):
                        if key in obj:
                            value=obj[key]
                            mark[key]=value if isinstance(value,(int,float,str)) else tuple(value)
                    markers.append(mark)
                if obj.type!="MESH" or not obj.data.materials or obj.get("role")=="native_structure":
                    continue
                # The completed station builds these surfaces with actual blocks.
                if obj.name.startswith(("L3 grand hall deck", "L3 removable ceiling", "L3 build grid",
                                        "L3 straight inside pressure wall", "L3 structural header",
                                        "L2 construction grid", "L2 flat deck", "L2 pressure roof", "L2 inner wall",
                                        "L2 modular room partition", "L2 lower bevel inward wall",
                                        "Suspended berth deck", "Shared lateral suspended bridge",
                                        "L3 traffic bridge deck")):
                    continue
                # Convert the actual mesh centre rather than its origin. A
                # long truss may straddle a tile, so record its complete AABB.
                midpoint=sum((Vector(v) for v in obj.bound_box),Vector())/8
                p=game_coordinates(obj.matrix_world @ midpoint-offset)
                group=(obj.get("role","trim"),*(math.floor(co/64) for co in p))
                groups[group].append(obj)
            for (role,*tile),objects in sorted(groups.items()):
                position=Vector([t*64+32 for t in tile])
                stem=id_name(branch.name)+"_"+id_name(role)+"_"+"_".join(
                    ("s"+str(abs(i))) if i<0 else ("n"+str(i)) for i in tile)
                file=output/(stem+".obj")
                detail=write_sector(file,objects,position,offset)
                sections.append(dict(file=file.name,part=branch.name,terminal=terminal,
                    material="heavy_stations.mtl",kind=role,origin=list(position),**detail))
    catalog={"schema":1,"axis":"minecraft X/Y/Z from Blender X/Z/Y",
             "scale_metres":1,"sections":sections,"anchors":markers}
    (output/"heavy_stations.json").write_text(json.dumps(catalog,indent=2)+"\n",encoding="utf-8")
    print(f"Exported {len(sections)} geometry sectors and {len(markers)} anchors to {output}")


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stage",choices=("all","ground","orbit"),default="all")
    parser.add_argument("--output",type=Path,default=Path(__file__).with_name("heavy_space_elevator.blend"))
    parser.add_argument("--export",type=Path)
    parser.add_argument("--assemble",type=Path,help="append an independently authored transport library")
    parser.add_argument("--export-existing",action="store_true",
                        help="export the loaded .blend without rebuilding/saving it")
    args=parser.parse_args(sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else [])
    if args.assemble:
        assemble(args.assemble,args.output)
    elif not args.export_existing:
        build(args.stage,args.output)
    if args.export:
        export_sections(args.export)
