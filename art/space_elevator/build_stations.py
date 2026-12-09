"""Build the editable station and mechanical interface assets in Blender.

The station layouts use Z up and metres. Coordinates within each station start
at its southwest bottom corner. Collection roots carry display translations.
"""

import argparse
import math
from pathlib import Path
import sys

import bpy
from mathutils import Vector


SCENE = "Space Elevator | Live"
GROUND = (-51.5, -16.5, 0)
ORBIT = (12.5, -8.5, 0)
LANES_X = (3.5, 9.5, 15.5, 21.5)
LANES_Y = (4.5, 12.5)
ROOM_RANGES = ((1, 8), (9, 16), (17, 24))
ROOM_DOORS = ((3, 6), (11, 14), (19, 22))
MATERIALS = {
    "graphite": ("SE · Graphite", (0.068, 0.084, 0.102), 0.63, 0.36),
    "steel": ("SE · Deck steel", (0.19, 0.27, 0.32), 0.60, 0.39),
    "titanium": ("SE · Ceramic titanium", (0.55, 0.64, 0.69), 0.32, 0.31),
    "warm": ("SE · Signal amber", (0.88, 0.31, 0.035), 0.23, 0.33),
    "cold": ("SE · Cold white", (0.56, 0.88, 1.0), 0.25, 0.25),
    "glass": ("SE · Polarized glazing", (0.055, 0.24, 0.34), 0.43, 0.23),
    "rail": ("SE · Rail contact", (0.29, 0.35, 0.40), 0.80, 0.27),
}

scene = None


def material(key):
    name, color, metallic, roughness = MATERIALS[key]
    item = bpy.data.materials.get(name)
    if item is None:
        item = bpy.data.materials.new(name)
    item.diffuse_color = (*color, 1.0)
    item.use_nodes = True
    node = next(n for n in item.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
    node.inputs["Base Color"].default_value = item.diffuse_color
    node.inputs["Metallic"].default_value = metallic
    node.inputs["Roughness"].default_value = roughness
    if key == "cold":
        node.inputs["Emission Color"].default_value = item.diffuse_color
        node.inputs["Emission Strength"].default_value = 0.65
    return item


def collection(name, owner=None):
    branch = bpy.data.collections.get(name) or bpy.data.collections.new(name)
    parent = scene.collection if owner is None else owner
    if branch.name not in parent.children:
        parent.children.link(branch)
    return branch


def clear_own(collection_name):
    group = bpy.data.collections.get(collection_name)
    if group is None:
        return
    for child in list(group.children):
        clear_own(child.name)
        bpy.data.collections.remove(child)
    for obj in list(group.objects):
        bpy.data.objects.remove(obj, do_unlink=True)


def point(branch, name, xyz, kind=None, parent=None):
    item = bpy.data.objects.new(name, None)
    branch.objects.link(item)
    item.parent = parent
    item.location = xyz
    item.empty_display_type = "PLAIN_AXES"
    item.empty_display_size = 0.22
    if kind is not None:
        item["role"] = kind
    return item


def box(branch, label, centre, size, key="steel", parent=None):
    a, b, c = (axis / 2.0 for axis in size)
    mesh = bpy.data.meshes.new(label)
    mesh.from_pydata(
        [(-a, -b, -c), (a, -b, -c), (a, b, -c), (-a, b, -c),
         (-a, -b, c), (a, -b, c), (a, b, c), (-a, b, c)],
        [], [(0, 3, 2, 1), (0, 1, 5, 4), (1, 2, 6, 5),
             (2, 3, 7, 6), (3, 0, 4, 7), (4, 5, 6, 7)],
    )
    item = bpy.data.objects.new(label, mesh)
    branch.objects.link(item)
    item.parent = parent
    item.location = centre
    mesh.materials.append(material(key))
    return item


def bounds(branch, label, lo, hi, key="steel", parent=None):
    if min(b-a for a, b in zip(lo, hi)) <= 0:
        raise ValueError(f"Empty bounds for {label}: {lo}, {hi}")
    centre = tuple((a+b)/2 for a, b in zip(lo, hi))
    return box(branch, label, centre, tuple(b-a for a, b in zip(lo, hi)), key, parent)


def beam(branch, label, a, b, width, key, parent):
    direction = Vector(b) - Vector(a)
    item = box(branch, label, (Vector(a) + Vector(b)) / 2, (width, width, direction.length), key, parent)
    item.rotation_mode = "QUATERNION"
    item.rotation_quaternion = direction.to_track_quat("Z", "Y")
    return item


def text(branch, message, at, scale, parent):
    curve = bpy.data.curves.new(message, 'FONT')
    curve.body = message
    curve.size = scale
    curve.align_x = "CENTER"
    obj = bpy.data.objects.new(message, curve)
    branch.objects.link(obj)
    obj.parent = parent
    obj.location = at
    curve.materials.append(material("cold"))
    return obj


def grid(branch, label, x0, x1, y0, y1, z, parent):
    segments = [
        ((x, y0, z), (x, y1, z))
        for x in range(x0 + 1, x1)
    ] + [
        ((x0, y, z), (x1, y, z))
        for y in range(y0 + 1, y1)
    ]
    # Actual floor remains flat. These narrow lines are cosmetic inlay guides.
    for i, (a, b) in enumerate(segments):
        x, y, _ = Vector(b) - Vector(a)
        box(branch, f"{label} grid {i:02}", (Vector(a)+Vector(b))/2,
            (max(abs(x), .018), max(abs(y), .018), .002), "graphite", parent)


def frame(branch, label, centre, width, height, orientation, parent):
    x, y, z = centre
    lateral = (1, 0) if orientation == "Y" else (0, 1)
    normal = (0, 1) if orientation == "Y" else (1, 0)
    def piece(suffix, dx, dz, span, tall, depth, key):
        size = (span, depth, tall) if orientation == "Y" else (depth, span, tall)
        return box(branch, f"{label} {suffix}", (x+lateral[0]*dx,y+lateral[1]*dx,z+dz), size, key, parent)
    piece("low left post", -width/2-.12, 0, .24, height+.32, .48, "graphite")
    piece("low right post", width/2+.12, 0, .24, height+.32, .48, "graphite")
    piece("overhead beam", 0, height/2+.12, width+.5, .24, .50, "titanium")
    piece("overhead light", 0, height/2+.12, width*.72, .052, .516, "cold")
    for side in (-1, 1):
        spot = (x+normal[0]*side*.252, y+normal[1]*side*.252, z)
        point(branch, f"{label} face {'a' if side<0 else 'b'}", spot, "door_clearance", parent)


def corridor(branch, label, lo, hi, parent, openings=None):
    """Build a 3 m clear pressure passage on the given rectangle."""
    x0,y0,z = lo
    x1,y1,_ = hi
    bounds(branch, f"{label} floor", (x0,y0,z-.38), (x1,y1,z), "graphite", parent)
    bounds(branch, f"{label} roof", (x0,y0,z+3), (x1,y1,z+3.24), "titanium", parent)
    long_x = x1-x0 > y1-y0
    u0,u1 = (x0,x1) if long_x else (y0,y1)
    flat = ((y0-.22,y0),(y1,y1+.22)) if long_x else ((x0-.22,x0),(x1,x1+.22))
    for i,(v0,v1) in enumerate(flat):
        gap = (openings or {}).get(i)
        if gap is None:
            spans = [(u0,u1)]
        else:
            spans = [(u0,gap[0]),(gap[1],u1)]
        for j,(u,v) in enumerate(spans):
            if u >= v:
                continue
            a,b = ((u,v0,z),(v,v1,z+3)) if long_x else ((v0,u,z),(v1,v,z+3))
            bounds(branch, f"{label} armored wall {i}.{j}", a, b, "titanium", parent)
            bounds(branch, f"{label} edge light {i}.{j}", (*a[:2],z+2.59), (*b[:2],z+2.65), "cold", parent)


def shell_wall(branch, tiles, root, label, orientation, q, start, end, openings,
               allowed, inner=False, top=6, low=1, windows=()):
    depth = 1
    opening_cells = {u for u0, u1 in openings for u in range(u0, u1)}
    frame_mat = "steel" if inner else "titanium"
    # The named Hatch panels are genuinely separate cells. Their interior and
    # exterior faces refer to the same block and can be replaced together.
    for u in range(start, end):
        for z in range(low, top):
            if u in opening_cells and z < low + 3:
                continue
            xyz = (u+.5, q+.5, z+.5) if orientation == "Y" else (q+.5,u+.5,z+.5)
            slot = u in allowed and z in (2,3) and u not in opening_cells
            part = tiles if slot else branch
            surface = "glass" if z == low+3 and u in windows and not inner else frame_mat
            panel = box(part, f"{label} {'HATCH' if slot else 'shell'} {u:02}.{z:02}", xyz, (1,depth,1), surface, root)
            if not slot:
                continue
            panel["block_cell"] = tuple(math.floor(d) for d in xyz)
            panel["role"] = "replaceable_control_interface"
            panel["orientation_axis"] = orientation
            panel["hatch_kind"] = "energy,item,fluid"
            panel["surface"] = "interior_partition" if inner else "external_bulkhead"
    for a,b in openings:
        xyz = ((a+b)/2,q+.5,low+1.5) if orientation == "Y" else (q+.5,(a+b)/2,low+1.5)
        frame(branch, label + " door", xyz, b-a, 3, orientation, root)


def ground_station():
    clear_own("SE_Ground_Core")
    main = collection("SE_Ground_Core")
    hull = collection("SE_Ground_Structure", main)
    appliances = collection("SE_Ground_Utilities", main)
    lattice = collection("SE_Ground_1m_Grid", main)
    slots = collection("SE_Ground_Replaceable_Hatches", main)
    apertures = collection("SE_Ground_Docking_Anchors", main)
    tower = collection("SE_Ground_Tension_Tower", main)
    root = point(main, "SE Ground Datum", GROUND, "station_corner")
    root["physical_box_m"] = (33, 33, 9)
    root["walkable_hall_m"] = (29, 29, 5)

    bounds(hull, "Ground grade slab", (0,0,0), (33,33,1), "graphite", root)
    bounds(hull, "Ground interior deck", (1,1,.8), (32,32,1), "steel", root)
    grid(lattice, "Ground candidate build cells", 1,32,1,32,1.003,root)
    for orient, plane, name in [("Y",0,"South Gate"),("Y",32,"North Utilities"),
                                ("X",0,"West Service"),("X",32,"East Service")]:
        openings = ((14,19),) if orient == "Y" and plane == 0 else ((15,18),)
        interface_span = set(range(2,31)) - set(range(12,21))
        shell_wall(hull, slots, root, name, orient, plane, 1 if orient=="Y" else 0,
                   32 if orient=="Y" else 33, openings, interface_span,
                   windows=range(4,30))

    for x in (1, 28):
        for y in (1, 28):
            bounds(hull, "Ground buttress foundation", (x,y,1), (x+4,y+4,9), "graphite", root)
            bounds(appliances, "Column armor plate", (x+.3,y+.3,4),
                   (x+3.7,y+3.7,7), "titanium", root)
            bounds(appliances, "Column signal band", (x+.12,y+.12,7),
                   (x+3.88,y+3.88,7.28), "warm", root)
    for lo, hi in [((0,0,5),(5,33,9)),((28,0,5),(33,33,9)),
                   ((5,0,5),(15,5,9)),((18,0,5),(28,5,9)),
                   ((15,0,5),(18,2,9)),((5,28,5),(28,33,9))]:
        bounds(hull, "Mechanical roof plate", lo, hi, "graphite", root)
        bounds(appliances, "Roof skin", (lo[0],lo[1],hi[2]-.19), hi, "titanium", root)
    for y in (0.18, 32.82):
        for x in (5.5, 9.5, 13.5, 19.5, 23.5, 27.5):
            box(appliances, "Ground sunken machine bay", (x,y,6.85), (3.1,.48,2.18), "graphite", root)
            box(appliances, "Ground bus rail", (x,y,7.78), (2.7,.51,.075), "cold", root)
    title = text(appliances, "GROUND TERMINAL  /  TRANSIT", (16.5,.08,7.15), .81, root)
    title.rotation_euler.x = math.pi / 2
    bounds(hull, "Roof boarding aisle", (5,15,8), (28,18,9), "steel", root)
    for y in (15.04,17.96):
        box(appliances, "Boarding aisle floor stripe", (16.5,y,9.003),
            (22.82,.079,.006), "cold", root)
    bounds(hull, "South platform crossover", (5,5,8), (28,8,9), "steel", root)
    for x0 in (14.9,18.1):
        box(hull, "Elevator shaft cheek", (x0, 3.5,5), (.20,2.8,8), "steel", root)
        box(appliances, "Elevator shaft register", (x0,2.04,5), (.19,.09,7.7), "cold", root)
    point(apertures, "SE Ground Player Lift Lower", (16.5,3.5,1), "player_lift_landing", root)
    point(apertures, "SE Ground Player Lift Upper", (16.5,3.5,9), "player_lift_landing", root)
    for x in (3.8,29.2):
        box(appliances, "Terrestrial feed transformer", (x,24,2.1),(2.6,2.8,2.2), "steel", root)
        box(appliances, "Terrestrial feed warning", (x,22.58,2.35),(2.3,.045,.25), "warm", root)
        box(appliances, "Terrestrial feed contact band", (x,22.559,2.8),(1.82,.021,.06), "cold", root)
    point(apertures, "SE Ground Power Feed", (2.5,23.5,2.5), "ground_orbit_power_feed", root)

    # Above the terminal, each centreline has the same X/Y offset as the span.
    for col, local_x in enumerate(LANES_X):
        for row, local_y in enumerate(LANES_Y):
            x, y = local_x + 4, local_y + 8
            k = row*4 + col + 1
            marker = point(apertures, f"SE Ground Rail {k:02}", (x,y,105), "rail_axis", root)
            marker["lane"] = k
            point(apertures, f"SE Ground Cabin Dock {k:02}", (x,y,9), "five_metre_cabin_datum", root)
            for sig in (-1,1):
                box(appliances, "Per-lane guide edge", (x, y + sig*2.6, 9.35), (4.8,.14,.7), "rail", root)
                box(appliances, "Per-lane positioning light", (x, y + sig*2.7, 9.48), (3.8,.08,.058), "cold", root)

    # Keep the four outboard columns and their braces beyond the swept car boxes.
    for x in (2.6,30.4):
        for y in (3,30):
            box(tower, "Tower compression chord", (x,y,57), (1.25,1.25,96), "graphite", root)
            box(tower, "Exposed structural sleeve", (x,y,13), (1.85,1.85,8), "titanium", root)
    for i in range(8):
        z0, z1=9+12*i, 9+12*(i+1)
        for x in (2.6,30.4):
            for sign in (-1,1):
                head_y, tail_y = ((3,30) if sign > 0 else (30,3))
                beam(tower, "Tower transverse bracing", (x,head_y,z0),(x,tail_y,z1),.49,"steel",root)
        for y in (3,30):
            box(tower, "Ring truss cap", (16.5,y,z0+.26), (29,1.45,.52), "titanium", root)
            beam(tower, "Tower fore-aft lattice", (2.6,y,z0),
                 (30.4,y,z1) if i%2 else (30.4,y,z0+6), .44, "steel", root)
            if not i%2:
                box(tower, "Tall platform caution listing", (16.5,y,z0+.59), (3.9,.56,.051), "warm", root)
    for y in (3,30):
        box(tower, "Tower saddle beam", (16.5,y,104.54), (31,2.04,.92), "titanium", root)
    for x in (2.6,30.4):
        box(tower, "Tower tension ring", (x,16.5,104.54), (1.3,28,.92), "titanium", root)
    point(apertures, "SE Ground Tether Joint", (16.5,16.5,105), "repeatable_tether_origin", root)


def orbital_station():
    clear_own("SE_Orbital_Core")
    main = collection("SE_Orbital_Core")
    hull = collection("SE_Orbital_Shell", main)
    inner = collection("SE_Orbital_Pressurized_Partitions", main)
    slots = collection("SE_Orbital_Replaceable_Hatches", main)
    roofs = collection("SE_Orbital_Roof", main)
    gridlines = collection("SE_Orbital_1m_Grid", main)
    details = collection("SE_Orbital_Airlocks_And_Utilities", main)
    joints = collection("SE_Orbital_Module_And_Cable_Anchors", main)
    docking = collection("SE_Orbital_Docking_Underdeck", main)
    counter = collection("SE_Orbital_Counterweight", main)
    root = point(main, "SE Orbit Datum", ORBIT, "station_corner")
    root["physical_box_m"] = (25,17,11)
    root["walkable_room_m"] = (7,5,5)
    root["grid_metres"] = 1.0
    root["build_volume_definition"] = "Rows 1..6 and 11..16; three rooms per row; floor z=1, roof z=6"

    bounds(hull, "Orbital pressure deck", (0,0,0), (25,17,1), "steel", root)
    grid(gridlines,"Orbital",1,24,1,16,1.003,root)
    for q,name in [(0,"South"),(16,"North")]:
        shell_wall(hull, slots, root, name, "Y", q, 1,24,((11,14),), set(range(1,24)),
                   windows={2,3,4,6,7,8,10,14,16,17,18,20,21,22})
    for q,name in [(0,"West"),(24,"East")]:
        shell_wall(hull, slots, root, name, "X", q, 0,17,((7,10),), set(range(1,16)),
                   windows={2,3,5,6,10,11,13,14})
    for q,name in [(6,"South interior"),(10,"North interior")]:
        shell_wall(inner, slots, root, name, "Y", q, 1,24,ROOM_DOORS,
                   set(range(1,24))-{8,16}, inner=True)
    for x in (8, 16):
        for bounds_y in ((1,6),(11,16)):
            shell_wall(inner, slots, root, f"Inner rib x={x} y={bounds_y[0]}", "X", x,
                       *bounds_y, (), range(bounds_y[0]+1,bounds_y[1]-1), inner=True)

    # Separate collection so the user can switch between a sealed station and
    # the open plan shown in a live viewport.
    bounds(roofs, "Removable habitation ceiling", (0,0,6), (25,17,7), "titanium", root)
    for y in (2,14):
        for x in (3,9,15,21):
            box(roofs, "Orbital roof equipment rib", (x,y,8.38), (4.68,2.63,2.76), "graphite", root)
            box(roofs, "Orbital roof protective cap", (x,y,10.63), (4.84,2.81,.74), "titanium", root)
            box(roofs, "Orbital roof electrical indication", (x,y+1.34,9.54), (3.4,.08,.18), "warm", root)
    # Removable roof hides only the upper technical tier during layout review.
    roofs.hide_viewport = True
    roofs.hide_render = True
    roofs["preview_cutaway"] = True
    for y in (.18,16.82):
        box(details, "Continuous outer caution stripe", (12.5,y,5.11), (24.5,.54,.16), "warm", root)
    for x in (.17,24.83):
        box(details, "Longitudinal corner sill signal", (x,8.5,.57), (.37,16,.115), "cold", root)
    for row, y in enumerate((3.35,13.65)):
        for col, (a,b) in enumerate(ROOM_RANGES):
            centre = ((a+b)/2, y)
            zone = point(joints, f"SE Orbit Build Room {row*3 + col + 1:02}",
                         (*centre,1), "player_buildable_room", root)
            zone["minimum_m"] = (a,1 if row == 0 else 11,1)
            zone["maximum_m"] = (b,6 if row == 0 else 16,6)
            text(gridlines, f"{'S' if row == 0 else 'N'}{col+1:02}", (*centre,1.008), .42, root)
    for name, xy, normal in [
         ("bay_east", (25,8.5), (1,0,0)), ("bay_west", (0,8.5), (-1,0,0)),
         ("bay_north", (12.5,17), (0,1,0)), ("crew_airlock_south", (12.5,0), (0,-1,0))]:
        joint = point(joints, name, (*xy,1), "three_metre_portal_deck", root)
        joint["normal"] = normal
        joint["opening_m"] = (3,3)
        x,y=xy
        dx,dy=normal[0],normal[1]
        box(details, f"{name} anchoring sill", (x+dx*.5,y+dy*.5,.72),
            (3.8,1.4,.56) if dy else (1.4,3.8,.56), "rail", root)
        for k in (-1,1):
            box(details, f"{name} contact latch", (x-dy*k*1.88,y+dx*k*1.88,2.5),
                (.31,.67,2.6) if dy else (.67,.31,2.6), "warm", root)

    # Underslung eight-pod terminal. No rail or support crosses the six rooms.
    bounds(docking, "Underslung central walking deck", (0,7,-10), (25,10,-9), "steel", root)
    for x in (0.25,24.75):
        box(docking, "Terminal outboard suspension column", (x,6.5,-4.75),
            (.5,1,9.5), "graphite", root)
        for y in (1,16):
            beam(docking, "Terminal suspension diagonal", (x,y,-.25),(x,8.5,-9.25),
                 .29,"rail",root)
    for col,x in enumerate(LANES_X):
        for row,y in enumerate(LANES_Y):
            k = row * 4 + col + 1
            dock = point(joints, f"SE Orbit Cabin Dock {k:02}", (x,y,-10), "five_metre_cabin_datum", root)
            dock["lane"] = k
            point(joints, f"SE Orbit Rail {k:02}", (x,y,-10), "rail_axis", root)
            for sx in (-1,1):
                box(docking, "Docking side rail", (x+sx*2.6,y,-5.5), (.18,4.7,7.6), "rail", root)
                box(docking, "Docking shoe and indicator", (x+sx*2.53,y,-8.98), (.21,1.7,.17), "warm", root)
            box(docking,"Docking roof mount", (x,y,-1.53), (4.88,4.88,.50), "graphite", root)
    point(joints, "SE Orbit Tether Joint", (12.5,8.5,-10), "repeatable_tether_origin", root)

    # The lower cabin concourse returns to the upper pressure deck through
    # an exterior lift. The stairs/shaft do not consume buildable room cells.
    corridor(docking, "Lower airlock deck link", (-5,7,-9),(0,10,-9),root,{0:(-5,-2)})
    corridor(docking, "Protected south service run", (-5,-5,-9),(-2,7,-9),root,{1:(-5,-2)})
    corridor(docking, "Airlock approach", (-2,-5,-9),(11,-2,-9),root)
    bounds(docking, "Transfer lift east panel", (14,-5,-9), (14.25,0,4), "titanium", root)
    bounds(docking, "Transfer lift west upper panel", (10.75,-5,-6), (11,0,4), "titanium", root)
    bounds(docking, "Transfer lift west jamb", (10.75,-2,-9), (11,0,-6), "titanium", root)
    box(docking, "Transfer lift mechanical guide", (14.04,-3.9,-3.3),
        (.085,.18,11.4), "rail", root)
    bounds(docking, "Transfer lift aft face", (11,-5.22,-9),(14.25,-5,4), "graphite", root)
    bounds(docking, "Transfer lift canopy", (10.75,-5,4),(14.5,0,4.35), "titanium", root)
    bounds(docking, "Upper transfer sill", (11,-2,.60),(14,0,1), "rail", root)
    bounds(docking, "Transfer lift floor at lower stop", (11,-5,-9.15),(14,-2,-9), "rail", root)
    point(joints, "SE Orbital Player Lift Lower", (12.5,-3.5,-9), "player_lift_landing", root)
    point(joints, "SE Orbital Player Lift Upper", (12.5,-3.5,1), "player_lift_landing", root)
    for x in (3,22):
        beam(details, "Solar wing strut", (x,16.7,4.6), (x,22,4.8), .30, "rail", root)
        for y in (19.5,21.5,23.5):
            box(details, "Solar wafer panel", (x,y,4.8),(4.8,1.75,.16), "graphite", root)
            for strip in range(4):
                box(details, "Blue solar wafer", (x-1.8+strip*1.2,y,4.892),
                    (1.04,1.52,.025), "glass", root)

    # A rigid bifurcated yoke routes tension round the station and keeps the
    # pressure envelope clear for players.
    for x in (-2,27):
        for side,y in [(-1,3.4),(1,13.6)]:
            beam(counter, "Counterweight yoke", (x,y,-7.5),(x,y,11),
                 .62,"graphite",root)
            beam(counter, "Yoke rising lattice", (x,y,11),(12.5,8.5+side*1.58,17),
                 .72,"titanium",root)
            beam(counter, "Yoke stabilizer", (x,y,-1),(x,y+side*3,3),
                 .31,"rail",root)
    for z in (17.6,19.6,21.6):
        box(counter, "Stacked counterweight casting", (12.5,8.5,z),
            (8.5,4.8,1.6), "graphite", root)
        for side in (-1,1):
            box(counter, "Counterweight armored side", (12.5,8.5+side*2.38,z),
                (7.6,.22,1.32), "titanium", root)
    box(counter, "Counterweight primary tension pin", (12.5,8.5,23.75),
        (2.2,2.2,3.2), "warm", root)


def interfaces():
    clear_own("SE_Control_Interfaces")
    main = collection("SE_Control_Interfaces")
    root = point(main, "SE Interface Datum", (0,23,0), "asset_display_corner")
    for i, name in enumerate(("wall A", "walkable deck", "wall B")):
        template = name.replace(" ", "_")
        case = point(main, f"control_interface_{template}", (i*3,0,0),
                     "one_metre_replaceable_hatch", root)
        case["cell_m"] = (1,1,1)
        case["visible_protrusion_m"] = .0625
        case["collision_cell_m"] = (1,1,1)
        # The frame components lie beside the GT Hatch aperture. The sample
        # insert is a detachable showpiece used to check its visible four sides.
        deck = i == 1
        panel = box(main, f"{name} replaceable demonstration Hatch", (.5,.5,.5),
                    (.78,.78,1) if deck else (.78,1,.78), "steel", case)
        panel["role"] = "sample_only_actual_gt_block_renders_at_runtime"
        for edge in (.055, .945):
            box(main, f"{name} left/right trim", (edge,.5,.5),
                (.11,1,.12) if deck else (.11,1,1), "graphite", case)
        for edge in (.055,.945):
            if deck:
                box(main, f"{name} deck lip", (.5,edge,.94), (.78,.11,.12), "titanium", case)
            else:
                box(main, f"{name} sill lintel", (.5,.5,edge), (.78,1.0625,.11), "titanium", case)
        if deck:
            box(main, "Flush deck status bands", (.5,.47,1), (.50,.05,.002), "cold", case)
        else:
            box(main, "Wall status bands", (.5,-.03125,.80), (.69,.0625,.035), "warm", case)
            box(main, "Visible GT side seam demonstration", (.5,-.026,.48), (.58,.052,.14), "cold", case)
        text(main, name.upper(), (.5,-1.15,.015), .20, case)


def set_view(target, distance, direction):
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type != "VIEW_3D":
                continue
            view = area.spaces.active
            view.clip_end = 1500
            view.overlay.show_floor = False
            view.overlay.show_axis_x = False
            view.overlay.show_axis_y = False
            view.overlay.show_extras = False
            view.overlay.show_relationship_lines = False
            view.overlay.show_cursor = False
            view.shading.type = "SOLID"
            view.shading.color_type = "MATERIAL"
            view.shading.show_cavity = True
            view.shading.cavity_type = "BOTH"
            view.shading.show_shadows = True
            view.region_3d.view_location = target
            view.region_3d.view_distance = distance
            view.region_3d.view_rotation = Vector(direction).to_track_quat("-Z", "Y")
            view.region_3d.view_perspective = "ORTHO"


def build(stage, output=None):
    global scene
    scene = bpy.data.scenes.get(SCENE) or bpy.data.scenes.new(SCENE)
    bpy.context.window.scene = scene
    scene.unit_settings.system = "METRIC"
    scene.unit_settings.scale_length = 1.0
    scene.unit_settings.length_unit = 'METERS'
    if stage in ("ground", "all"):
        ground_station()
        set_view((-33,0,49), 142, (.48,.74,-.56))
    if stage in ("orbit", "all"):
        orbital_station()
        set_view((27,0,3), 49, (.42,.76,-.62))
    if stage in ("interfaces", "all"):
        interfaces()
        set_view((29,0,2), 56, (.42,.76,-.70))
    if output is not None:
        path = Path(output)
        path.parent.mkdir(parents=True, exist_ok=True)
        scene.tool_settings.snap_elements = {'INCREMENT'}
        bpy.ops.wm.save_as_mainfile(filepath=str(path))
    print(f"{scene.name}: {stage} · {len(scene.objects)} objects")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stage", choices=("all", "ground", "orbit", "interfaces"), default="all")
    parser.add_argument("--output", type=Path, default=Path(__file__).with_name("space_elevator.blend"))
    args = parser.parse_args(sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else [])
    build(args.stage,args.output)
