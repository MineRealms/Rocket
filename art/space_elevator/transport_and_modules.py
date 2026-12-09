"""Build the original Rocket space-elevator transport and industrial asset library.

    blender -b --factory-startup --python transport_and_modules.py

Z is elevation and one Blender unit is one Minecraft block. Asset parts keep local
origins. Only the Overview scene contains presentation offsets and cameras.
"""

from math import cos, pi, sin
from pathlib import Path

import bpy
from mathutils import Vector


OUTPUT = Path(__file__).resolve().parent / "transport_and_modules.blend"
LANE_X = (-9, -3, 3, 9)
LANE_Y = (-4, 4)
CABLE_LENGTH = 32
ASSET_NAMES = (
    "SE_Cable_32m",
    "SE_Pod_Passenger",
    "SE_Pod_Cargo",
    "SE_Module_Assembly",
    "SE_Module_Extraction",
    "SE_Module_Mining",
)


def material(name, color, metal=0.0, roughness=0.42, glow=0.0):
    result = bpy.data.materials.new("SE " + name)
    result.diffuse_color = (*color, 1.0)
    result.use_nodes = True
    shader = next(node for node in result.node_tree.nodes if node.type == "BSDF_PRINCIPLED")
    shader.inputs["Base Color"].default_value = (*color, 1.0)
    shader.inputs["Metallic"].default_value = metal
    shader.inputs["Roughness"].default_value = roughness
    if glow:
        shader.inputs["Emission Color"].default_value = (*color, 1.0)
        shader.inputs["Emission Strength"].default_value = glow
    return result


def palette():
    return {
        "frame": material("Graphite load frame", (.075, .107, .132), .75),
        "steel": material("Brushed titanium", (.27, .34, .40), .78),
        "armor": material("Ivory ceramic armor", (.68, .74, .72), .24),
        "floor": material("Slate grip deck", (.12, .16, .18), .22, .7),
        "gold": material("Safety amber", (.97, .48, .09), .39),
        "light": material("Cold white luminaires", (.60, .87, 1.0), .05, .25, 2.3),
        "glass": material("Blue observation laminate", (.10, .34, .44), .39, .19),
        "rubber": material("Charcoal seals", (.021, .031, .038), .03, .69),
        "copper": material("Copper traction braid", (.44, .21, .097), .74),
        "cutaway": material("Blackened machine runners", (.044, .072, .088), .61),
    }


def collection(name, parent=None):
    result = bpy.data.collections.new(name)
    if parent is not None:
        parent.children.link(result)
    return result


def link_mesh(destination, name, verts, faces, finish, bevel=0.0):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], faces)
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    destination.objects.link(obj)
    if finish is not None:
        mesh.materials.append(finish)
    if bevel > 0:
        edge = obj.modifiers.new("Machined edge", "BEVEL")
        edge.width = bevel
        edge.segments = 2
    return obj


BOX_FACES = ((0, 2, 3, 1), (4, 5, 7, 6), (0, 1, 5, 4),
             (2, 6, 7, 3), (0, 4, 6, 2), (1, 3, 7, 5))


def cube(destination, name, center, size, finish=None, bevel=0.0):
    dx, dy, dz = (value * .5 for value in size)
    verts = [(x, y, z) for z in (-dz, dz) for y in (-dy, dy) for x in (-dx, dx)]
    obj = link_mesh(destination, name, verts, BOX_FACES, finish, bevel)
    obj.location = center
    return obj


def volume(destination, name, lo, hi, finish=None, bevel=0.0):
    center = [(a + b) / 2 for a, b in zip(lo, hi)]
    size = [b - a for a, b in zip(lo, hi)]
    return cube(destination, name, center, size, finish, bevel)


def beam(destination, name, start, end, width, height, finish, bevel=0.018):
    start, end = Vector(start), Vector(end)
    offset = end - start
    obj = cube(destination, name, (start + end) / 2, (width, height, offset.length), finish, bevel)
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = offset.to_track_quat("Z", "Y")
    return obj


def cylinder(destination, name, center, radius, length, finish, vertices=16):
    points = [(radius * cos(2 * pi * i / vertices), radius * sin(2 * pi * i / vertices), z)
              for z in (-length / 2, length / 2) for i in range(vertices)]
    faces = [tuple(reversed(range(vertices))), tuple(range(vertices, 2 * vertices))]
    for i in range(vertices):
        n = (i + 1) % vertices
        faces.append((i, n, n + vertices, i + vertices))
    obj = link_mesh(destination, name, points, faces, finish, .018)
    obj.location = center
    return obj


def lower_pod_profile(asset, floor, height_scale, width_scale=1):
    """Keep the boarding floor fixed and leave the rail contact depth untouched."""
    for obj in asset.all_objects:
        transform = obj.matrix_basis.copy()
        if obj.type == "MESH":
            inverse = transform.inverted()
            for vertex in obj.data.vertices:
                p = transform @ vertex.co
                p.x *= width_scale
                p.z = floor + (p.z - floor) * height_scale if p.z > floor else p.z
                vertex.co = inverse @ p
        elif obj.type == "EMPTY":
            obj.location.x *= width_scale
            if obj.location.z > floor:
                obj.location.z = floor + (obj.location.z - floor) * height_scale


def docking_thruster(destination, paint, x, y, scale):
    cube(destination, "Armored thruster mount", (x, y, .65 * scale),
         (1.38 * scale, 1.51 * scale, 1.30 * scale), paint["frame"], .13 * scale)
    for name, radius, z, height, key in (
            ("Combustion skirt", .57, .44, .65, "steel"),
            ("Flared nozzle lip", .65, .19, .18, "copper"),
            ("Recessed nozzle throat", .47, .099, .065, "rubber")):
        cylinder(destination, name, (x, y, z * scale), radius * scale, height * scale, paint[key])
    cube(destination, "Boost module status lamp", (x, y + .76 * scale, .92 * scale),
         (.5 * scale, .042 * scale, .075 * scale), paint["light"])


def datum(destination, name, position, purpose, yaw=0):
    obj = bpy.data.objects.new(name, None)
    destination.objects.link(obj)
    obj.location = position
    obj.rotation_euler.z = yaw
    obj.empty_display_type = "ARROWS"
    obj.empty_display_size = .55
    obj["role"] = purpose
    return obj


def collider(destination, name, lo, hi):
    obj = volume(destination, name, lo, hi)
    obj["role"] = "collision_aabb"
    obj.display_type = "WIRE"
    obj.hide_render = True
    return obj


def subdivide_asset(asset, prefix):
    visual = collection(prefix + "_Visual", asset)
    physics = collection(prefix + "_Collision", asset)
    physics.hide_render = True
    physics.hide_viewport = True
    return visual, physics, collection(prefix + "_Anchors", asset)


def cable(root, paint):
    asset = collection(ASSET_NAMES[0], root)
    asset["pitch_m"] = CABLE_LENGTH
    visual, physics, anchors = subdivide_asset(asset, "Cable")
    for x in LANE_X:
        cube(visual, f"Load ribbon {x:+}", (x, 0, 16), (1.02, .72, 32), paint["frame"])
        for dx in (-.35, .35):
            cube(visual, "Tensile reinforcement", (x + dx, 0, 16), (.12, .77, 32), paint["steel"])
        for side in (-1, 1):
            track = 1.40 * side
            for dx in (-.68, .68):
                cube(visual, "Rail | web", (x + dx, track, 16), (.22, .16, 32), paint["frame"])
                cube(visual, "Rail | contact cap", (x + dx, track + .07 * side, 16),
                     (.35, .06, 32), paint["steel"])
                lo_y, hi_y = sorted((side * 1.44, side * 1.50))
                collider(physics, "Static rail face", (x + dx - .175, lo_y, 0),
                         (x + dx + .175, hi_y, 32))
            cube(visual, "Rack | braided traction", (x, track - .12 * side, 16),
                 (.46, .19, 32), paint["copper"])
            for dx, color in ((-.20, "gold"), (.20, "copper")):
                cube(visual, "Armored flat electrical bus", (x + dx, .63 * side, 16),
                     (.10, .16, 32), paint[color])
            cube(visual, "Fiber tape raceway", (x - .55, .58 * side, 16),
                 (.12, .09, 32), paint["glass"])
            for z in (2, 6, 10, 14, 18, 22, 26, 30):
                cube(visual, "Rail collar", (x, .81 * side, z), (1.81, 1.1, .31),
                     paint["steel"], .045)
                cube(visual, "Collar shear key", (x, track, z), (.48, .18, .65),
                     paint["gold"], .025)
                cube(visual, "Track occupancy lamp", (x + .89, track, z), (.095, .20, .36),
                     paint["light"])
    for z in (3, 11, 19, 27):
        cube(visual, "Cross-spine load spreader", (0, 0, z), (19.25, .63, .37), paint["frame"], .035)
        for left, right in zip(LANE_X, LANE_X[1:]):
            beam(visual, "Cross-spine shear truss", (left, 0, z - 1.3), (right, 0, z + 1.3),
                 .20, .26, paint["steel"])
        for x in (-10.5, 10.5):
            cube(visual, "Edge service marker", (x, 0, z), (.38, .48, .6), paint["gold"], .06)
    for x in (-10.5, 10.5):
        cube(visual, "Lateral armored tension band", (x, 0, 16), (.25, .4, 32), paint["frame"])
    for index, (x, y) in enumerate((x, y) for y in LANE_Y for x in LANE_X):
        for z, end in ((0, "base"), (32, "tip")):
            datum(anchors, f"lane_{index}_{end}", (x, y, z), "transport_lane_center", pi if y < 0 else 0)
    for z in (0, 32):
        datum(anchors, f"cable_splice_{z:02}", (0, 0, z), "cable_segment_joint")
    for x in LANE_X:
        collider(physics, "Static primary ribbon", (x - .51, -.36, 0), (x + .51, .36, 32))
    return asset


def pod(root, paint, passenger):
    mode = "Passenger" if passenger else "Cargo"
    asset = collection("SE_Pod_" + mode, root)
    asset["outer_envelope_m"] = (5.9, 5.0, 5.3)
    asset["interior_clear_height_m"] = 2.84
    visual, physics, anchors = subdivide_asset(asset, mode)
    body = collection(mode + "_Hull", visual)
    doors = collection(mode + "_Door_Leaves", visual)
    equipment = collection(mode + "_Removable_Fittings", visual)
    door_proxies = collection(mode + "_Closed_Door_Proxies", physics)
    volume(body, mode + " deck", (-2.5, -2.5, 0), (2.5, 2.5, 1), paint["frame"], .07)
    volume(body, mode + " ceiling", (-2.5, -2.5, 5), (2.5, 2.5, 6), paint["armor"], .08)
    for x, side in ((-2, "port"), (2, "starboard")):
        if passenger:
            cube(body, side + " window sill", (x, 0, 1.5), (1, 5, 1), paint["armor"], .035)
            cube(body, side + " upper beam", (x, 0, 4.65), (1, 5, .7), paint["armor"], .035)
            for y in (-1.67, 0, 1.67):
                cube(body, side + " window stile", (x, y, 3.15), (1, .24, 2.3), paint["frame"], .025)
            for y in (-.84, .84):
                cube(body, side + " glazing", (x + (x / 2) * .36, y, 3.15),
                     (.11, 1.42, 2.3), paint["glass"], .045)
        else:
            cube(body, side + " armor wall", (x, 0, 3), (1, 5, 4), paint["frame"], .055)
            for y in (-1.6, 0, 1.6):
                cube(body, side + " stiffened cargo panel", (x + (x / 2) * .48, y, 3.05),
                     (.04, 1.38, 3.08), paint["armor"], .018)
                for z in (1.55, 4.55):
                    cube(body, "Panel anchor", (x + (x / 2) * .47, y, z),
                         (.06, .47, .23), paint["gold"], .025)
        for y in (-2.17, 2.17):
            cube(body, "Entry corner structure", (x, y, 3), (1, .58, 4), paint["frame"], .03)
    for y in (-2, 2):
        cube(body, "Door lintel", (0, y, 4.5), (3, 1, 1), paint["armor"], .04)
        for x in (-1.45, 1.45):
            cube(body, "Airlock jamb seal", (x, y, 2.5), (.1, .9, 3), paint["rubber"])
            cube(body, "Status indicator", (x * 1.13, y * 1.245, 3.62), (.17, .015, .43), paint["light"])
        for side in (-1, 1):
            x = .74 * side
            cube(doors, "Sliding door base", (x, y, 1.66), (1.46, .18, 1.32), paint["steel"], .04)
            cube(doors, "Laminated forward observation pane", (x, y, 3.03),
                 (1.26, .12, 1.47), paint["glass"], .035)
            cube(doors, "Sliding door header", (x, y, 3.91), (1.46, .18, .24), paint["steel"], .03)
            cube(doors, "Sliding door safety sash", (.13 * side, y * 1.061, 2.51),
                 (.18, .035, 2.78), paint["gold"], .025)
        datum(anchors, "dock_a" if y < 0 else "dock_b", (0, 1.25 * y, 1), "airtight_dock_threshold",
              0 if y < 0 else pi)
        datum(anchors, "door_a_slide" if y < 0 else "door_b_slide", (0, y, 2.5), "door_animation_origin")
        seal = collider(door_proxies, "Door closed surface", (-1.5, y - .09, 1), (1.5, y + .09, 4))
        seal["applies_when_door_closed"] = "a" if y < 0 else "b"
    for x in (-1.72, 1.72):
        cube(body, "Roof suspension beam", (x, 0, 6.42), (.37, 4.6, .73), paint["frame"], .075)
        for y in (-1.35, 1.35):
            cube(body, "Damped roof mount", (x, y, 6.83), (.72, .64, .27), paint["steel"], .06)
            cube(body, "Rail clutch wheel housing", (x * .40, y * 1.65, 5.76),
                 (.73, .49, .84), paint["frame"], .065)
            roller = cylinder(body, "Rail wheel", (x * .40, y * 1.60, 5.79), .29, .31, paint["copper"])
            roller.rotation_euler.y = pi / 2
    cube(body, "Roof guidance datum cap", (0, 0, 6.945), (.55, .64, .11), paint["frame"], .035)
    for y in (-.97, .97):
        cube(body, "Interior ceiling luminaire", (0, y, 5.025), (1.4, .12, .05), paint["light"])
    for x in (-1.04, 1.04):
        if passenger:
            cube(equipment, "Removable seat base", (x, 1.04, 1.29), (.58, .67, .57), paint["steel"], .07)
            cube(equipment, "Removable seat cushion", (x, 1.02, 1.58), (.61, .63, .19), paint["rubber"], .07)
            cube(equipment, "Removable seat back", (x, 1.28, 1.95), (.58, .2, .67), paint["rubber"], .07)
            datum(anchors, f"seat_{x:+}", (x, .93, 1.58), "optional_passenger_seat")
        else:
            cube(equipment, "Removable pallet guides", (x, 0, 1.025), (.13, 2.60, .05), paint["gold"])
            for y in (-1, 1):
                cube(equipment, "Recessed pallet stop", (x, y, 1.11), (.38, .26, .22), paint["steel"], .02)
    datum(anchors, "traction_contact", (0, -2.5, 5.75), "rail_inner_contact_plane")
    datum(anchors, "pod_base", (0, 0, 0), "entity_origin")
    collider(physics, "Walkable deck", (-2.5, -2.5, 0), (2.5, 2.5, 1))
    collider(physics, "Walkable shell ceiling", (-2.5, -2.5, 5), (2.5, 2.5, 6))
    for _, lo, hi in (("port", -2.5, -1.5), ("starboard", 1.5, 2.5)):
        collider(physics, "Side wall", (lo, -2.5, 1), (hi, 2.5, 5))
    for y in (-2, 2):
        collider(physics, "Portal lintel", (-1.5, y - .5, 4), (1.5, y + .5, 5))
    lower_pod_profile(asset, 1, .71, 1.18)
    for x in (-2.12, 2.12):
        docking_thruster(body, paint, x, 1.5, .72)
    cube(equipment, "Forward controls", (0, 1.54, 1.56), (.96, .34, .82), paint["frame"], .055)
    cube(equipment, "Route status panel", (0, 1.39, 1.86), (.72, .025, .25), paint["light"], .018)
    return asset


def hatch_samples(destination, anchors, paint):
    samples = collection("Hatch demonstration panels", destination)
    for index, y in enumerate((2.5, 3.5, 4.5, 5.5)):
        for side in (-1, 1):
            wall_x = side * 6
            # Interior insert and exterior trim share the same square-meter wall cell.
            for sign in (-1, 1):
                surface = wall_x + sign * .5
                cube(samples, "One-meter Hatch fascia example", (surface, y, 2.5),
                     (.05, .83, .83), paint["steel"], .028)
                cube(samples, "Hatch recessed visual", (surface + sign * .026, y, 2.5),
                     (.01, .62, .62), paint["frame"], .019)
                cube(samples, "Hatch channel signal", (surface + sign * .036, y, 2.72),
                     (.01, .38, .07), paint["light"] if index < 2 else paint["gold"])
    for side in (-1, 1):
        for y_index in range(2, 7):
            for z_index in range(1, 5):
                hatch = datum(anchors, f"socket_{side:+}_{y_index}_{z_index}", (side * 6, y_index + .5, z_index + .5),
                              "one_meter_hatch_cell", side * pi / 2)
                hatch["inner_x_m"] = side * 5.5
                hatch["outer_x_m"] = side * 6.5


def module_shell(root, key, paint):
    asset = collection(f"SE_Module_{key}", root)
    asset["buildable_room_m"] = "X[-5.5,5.5], Y[1,7], Z[1,6] with docking plane at Y=0"
    asset["hatch_grid_pitch_m"] = 1
    visual, physics, anchors = subdivide_asset(asset, key)
    body = collection(key + "_Walkable_Shell", visual)
    equipment = collection(key + "_Optional_Equipment", visual)
    exterior = collection(key + "_Exterior_Details", visual)
    definitions = (
        ("Floor", (-6.5, 0, 0), (6.5, 17, 1)),
        ("Ceiling", (-6.5, 0, 6), (6.5, 17, 7)),
        ("Port wall", (-6.5, 0, 1), (-5.5, 17, 6)),
        ("Starboard wall", (5.5, 0, 1), (6.5, 17, 6)),
        ("Forward port wall", (-5.5, 0, 1), (-1.5, 1, 6)),
        ("Forward starboard wall", (1.5, 0, 1), (5.5, 1, 6)),
        ("Forward lintel", (-1.5, 0, 4), (1.5, 1, 6)),
        ("Rear wall", (-5.5, 16, 1), (5.5, 17, 6)),
    )
    for name, lo, hi in definitions:
        volume(body, name, lo, hi, paint["floor"] if name == "Floor" else paint["frame"])
        collider(physics, name, lo, hi)
    floor_marks = collection(key + "_Floor_Grid", visual)
    for index in range(12):
        cube(floor_marks, "Builder one meter grid | transverse", (index - 5.5, 4, 1.001),
             (.015, 6, .002), paint["steel"])
    for index in range(7):
        cube(floor_marks, "Builder one meter grid | longitudinal", (0, index + 1, 1.001),
             (11, .015, .002), paint["steel"])
    # Keep roof and interior cladding structurally separate for cutaway previews.
    roof = collection(key + "_Outer_Roof", exterior)
    for y in (2.5, 6.5, 10.5, 14.5):
        cube(roof, "Roof armor section", (0, y, 7.18), (10.74, 3.77, .36), paint["armor"], .085)
        for x in (-4.85, 4.85):
            cube(roof, "Roof tie strip", (x, y, 7.45), (.43, 3.59, .16), paint["steel"], .045)
    for side in (-1, 1):
        x = side * 6.52
        for y in (2.5, 5.5, 8.5, 11.5, 14.5):
            cube(exterior, "Hull panel | broad titanium skin", (x, y, 4.55),
                 (.09, 2.83, 2.16), paint["armor"], .04)
            cube(exterior, "Lower inspection skin", (x, y, 1.61), (.09, 2.82, .71), paint["steel"], .04)
            cube(exterior, "Lower cable curb", (x, y, .65), (.38, 2.83, .31), paint["rubber"], .03)
        cube(exterior, "Shear rail", (x, 8.5, 3.25), (.28, 16.8, .22), paint["gold"], .03)
        for y in (.55, 5.0, 10.0, 16.4):
            beam(exterior, "Hull shoulder strut", (x, y, 1.0), (x + .35 * side, y, 6.6),
                 .28, .41, paint["steel"])
        # Mounted trim stays above the interior contact plane.
        for y in (2.5, 5.5, 8.5, 11.5, 14.5):
            cube(exterior, "Interior upper wall wash", (side * 5.48, y, 5.23),
                 (.04, 1.62, .10), paint["light"])
    for x in (-1.72, 1.72):
        cube(exterior, "Recessed universal dock frame", (x, .08, 2.52),
             (.39, .26, 3.18), paint["steel"], .05)
        cube(exterior, "Dock status lamp", (x, -.064, 3.15), (.10, .03, .72), paint["light"])
    cube(exterior, "Universal dock transom", (0, -.03, 4.23), (3.76, .24, .47), paint["armor"], .07)
    cube(exterior, "Dock yellow threshold inset", (0, .44, .98), (3.05, .06, .04), paint["gold"])
    for x in (-4.17, 4.17):
        cube(exterior, "Dock bulkhead armor", (x, .045, 3.08), (3.06, .14, 3.48),
             paint["armor"], .09)
        cube(exterior, "Front service louver", (x, -.040, 2.47), (2.29, .038, .68),
             paint["rubber"], .04)
        for dz in (-.22, 0, .22):
            cube(exterior, "Louver blade", (x, -.064, 2.47 + dz), (2.08, .028, .073),
                 paint["steel"], .012)
        cube(exterior, "Distant endcap identifier", (x, -.052, 4.15), (1.05, .020, .22), paint["gold"], .02)
    datum(anchors, "station_bay_in", (0, 0, 1), "universal_3m_by_3m_dock")
    datum(anchors, "module_controller", (-2.5, .5, 2.5), "controller_cell_center")
    datum(anchors, "service_deck", (0, 4, 1), "open_rectangular_player_room")
    for x in (-2.5, 2.5):
        datum(anchors, f"power_bus_{x:+}", (x, 0, 2.5), "power_hatch_cell")
    hatch_samples(visual, anchors, paint)
    return asset, visual, equipment, exterior, anchors


def assembler(root, paint):
    asset, visual, equipment, exterior, anchors = module_shell(root, "Assembly", paint)
    for x in (-3.67, 3.67):
        cube(equipment, "Assembly cell foundation", (x, 11.65, 1.47), (2.28, 7.55, .94),
             paint["cutaway"], .09)
        for y in (8.75, 14.35):
            cube(equipment, "Arm foundation column", (x, y, 2.71), (1.46, 1.54, 2.47),
                 paint["armor"], .13)
            base, elbow, tool = (x, y, 3.85), (x * .78, y - .3, 4.89), (x * .42, y, 3.45)
            for start, end in ((base, elbow), (elbow, tool)):
                beam(equipment, "Articulated assembly manipulator", start, end,
                     .46, .57, paint["gold"], .11)
            cylinder(equipment, "Axis shoulder joint", base, .41, .48, paint["frame"])
            cube(equipment, "End manipulator", tool, (.58, .52, .41), paint["steel"], .075)
    for y in (9, 14.5):
        cube(equipment, "Part carrier pallets", (0, y, 1.25), (2.54, 2.4, .5), paint["steel"], .067)
        for x in (-.95, .95):
            cube(equipment, "Assembly bed registration rail", (x, y, 1.51),
                 (.15, 2.23, .09), paint["gold"])
    for x in (-5, 5):
        cube(exterior, "Roof assembly gantry post", (x, 10.7, 8.26), (.52, .78, 2.19),
             paint["frame"], .055)
    cube(exterior, "Assembly traveling bridge", (0, 10.7, 9.37), (10.58, .81, .54),
         paint["gold"], .078)
    datum(anchors, "finished_component_out", (0, 16, 1.5), "module_item_output")
    return asset


def extractor(root, paint):
    asset, visual, equipment, exterior, anchors = module_shell(root, "Extraction", paint)
    for x in (-3.45, 3.45):
        for y in (9.25, 13.25):
            cylinder(equipment, "Cryogenic receiver", (x, y, 2.82), 1.19, 3.33, paint["steel"])
            for z in (1.17, 2.15, 3.52, 4.45):
                cylinder(equipment, "Tank retention collar", (x, y, z), 1.24, .20, paint["armor"])
            cube(equipment, "Fluid valve inspection panel", (x, y - 1.16, 2.95),
                 (.65, .23, .63), paint["gold"], .045)
            cube(equipment, "Pump head", (x, y, 4.57), (.59, .68, .41), paint["frame"], .06)
        cube(exterior, "Cryogenic condenser base", (x, 11.4, 7.71), (1.67, 5.78, .52), paint["frame"], .08)
        for y in (9.3, 10.28, 11.26, 12.24, 13.22):
            cube(exterior, "Radiative cooling fin", (x, y, 8.12), (2.23, .15, .74), paint["steel"], .048)
    for start, end in (((0, 14.2, 7.31), (0, 16.2, 9.10)), ((0, 16.2, 9.10), (0, 18.13, 8.33))):
        beam(exterior, "Extraction docking boom", start, end, .55, .74, paint["gold"], .1)
    receiver = cylinder(exterior, "Extraction head | sealed service coupler", (0, 18.4, 8.3),
                        .56, .6, paint["frame"])
    receiver.rotation_euler.x = pi / 2
    datum(anchors, "bore_capture", (0, 18.74, 8.30), "fluid_extraction_target_aperture", pi)
    return asset


def drone(destination, paint, y):
    cube(destination, "Retriever drone nucleus", (0, y, 7.91), (1.42, 1.54, .57), paint["armor"], .12)
    for x in (-1.02, 1.02):
        cube(destination, "Retriever drone side drive", (x, y, 7.91), (.46, 1.29, .43), paint["frame"], .08)
        cube(destination, "Retriever status light", (x, y - .63, 7.92), (.26, .09, .08), paint["light"])
    cube(destination, "Retriever jaws", (0, y - .84, 7.76), (.68, .69, .27), paint["gold"], .06)


def miner(root, paint):
    asset, visual, equipment, exterior, anchors = module_shell(root, "Mining", paint)
    for y in (9.2, 13.7):
        cube(equipment, "Ore sorting train", (2.8, y, 1.71), (3.6, 3.5, 1.42), paint["steel"], .12)
        cube(equipment, "Screened classifier hopper", (2.8, y, 2.82), (2.83, 2.70, .87),
             paint["frame"], .13)
        for x in (1.62, 2.40, 3.18, 3.96):
            cube(equipment, "Crusher fin", (x, y, 3.27), (.22, 2.6, .42),
                 paint["gold"], .05)
        cube(equipment, "Ore return pallet", (-2.4, y, 1.29), (2.68, 2.6, .58), paint["cutaway"], .08)
    for x in (-3.1, 3.1):
        cube(exterior, "Retriever hangar armored girder", (x, 11.08, 8.55), (.42, 9.52, .53),
             paint["frame"], .07)
        for y in (7.0, 15.7):
            cube(exterior, "Retriever rail pier", (x, y, 7.75), (.48, .53, 1.02), paint["steel"], .05)
    for y in (9.0, 13.3):
        cube(exterior, "Retriever landing cradle", (0, y, 7.55), (5.80, 2.82, .31),
             paint["gold"], .08)
        drone(exterior, paint, y)
    datum(anchors, "drone_departure", (0, 17, 8.55), "mining_drone_launch_axis", pi)
    return asset


def instance(scene, asset, name, offset, angle=0.0):
    obj = bpy.data.objects.new(name, None)
    scene.collection.objects.link(obj)
    obj.instance_type = "COLLECTION"
    obj.instance_collection = asset
    obj.location = offset
    obj.rotation_euler.z = angle
    obj.empty_display_size = .01
    return obj


def camera(scene, name, pos, focus, span):
    data = bpy.data.cameras.new(name)
    data.type = "ORTHO"
    data.ortho_scale = span
    obj = bpy.data.objects.new(name, data)
    scene.collection.objects.link(obj)
    obj.location = pos
    obj.rotation_euler = (Vector(focus) - obj.location).to_track_quat("-Z", "Y").to_euler()
    return obj


def add_cutaway(scene, asset, offset):
    cut = collection(asset.name + "_Cutaway_Preview", scene.collection)
    skipped = ("ceiling", "roof", "starboard", "clutch", "airlock jamb",
               "hull shoulder strut", "rail pier", "upper wall wash")
    visual = next(child for child in asset.children if child.name.endswith("_Visual"))
    pieces = collection(asset.name + "_Cutaway_Pieces")
    for obj in visual.all_objects:
        if obj.type == "MESH" and not any(marker in obj.name.lower() for marker in skipped):
            pieces.objects.link(obj)
    obj = instance(scene, pieces, asset.name + " cutaway", offset)
    cut.objects.link(obj)
    scene.collection.objects.unlink(obj)


def scene_style(scene):
    scene.unit_settings.system = "METRIC"
    scene.unit_settings.length_unit = "METERS"
    scene.unit_settings.scale_length = 1
    scene.render.engine = "BLENDER_WORKBENCH"
    scene.render.resolution_x = 1540
    scene.render.resolution_y = 1040
    shading = scene.display.shading
    shading.light = "STUDIO"
    shading.color_type = "MATERIAL"
    shading.show_shadows = True
    shading.show_cavity = True
    shading.cavity_type = "BOTH"
    shading.background_type = "WORLD"
    scene.world = bpy.data.worlds.new(scene.name + " backdrop")
    scene.world.color = (.064, .083, .103)


def build():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    overview = bpy.context.scene
    overview.name = "Transport and Industry | Overview"
    catalog = bpy.data.scenes.new("Transport and Industry | Local Origins")
    cutaway = bpy.data.scenes.new("Transport and Industry | Interiors")
    scene_style(overview)
    scene_style(catalog)
    scene_style(cutaway)
    root = collection("SE_Transport_Industry_Assets", catalog.collection)
    paint = palette()
    assets = (cable(root, paint), pod(root, paint, True), pod(root, paint, False),
              assembler(root, paint), extractor(root, paint), miner(root, paint))
    offsets = ((-27, -8, 0), (-18, -12, 13), (-36, -12, 5),
               (-2, -15, 0), (14, -15, 0), (30, -15, 0))
    for i, (asset, pos) in enumerate(zip(assets, offsets)):
        instance(overview, asset, asset.name.removeprefix("SE_"), pos, pi if i in (1, 2) else 0)
    overview.camera = camera(overview, "Transport and industry assembly",
                             (83, -148, 85), (0, -4, 9), 86)
    cutaway_origins = ((-3.6, -11, 0), (3.6, -11, 0), (-16, 0, 0), (0, 0, 0), (16, 0, 0))
    for asset, offset in zip(assets[1:], cutaway_origins):
        add_cutaway(cutaway, asset, offset)
    cutaway.camera = camera(cutaway, "Grid aligned interiors",
                            (28, -58, 73), (0, 4, 1.5), 55)
    for workspace in bpy.data.workspaces:
        for screen in workspace.screens:
            for area in screen.areas:
                if area.type == "VIEW_3D":
                    space = area.spaces.active
                    space.clip_end = 800
                    space.shading.color_type = "MATERIAL"
                    space.overlay.show_extras = False
                    space.region_3d.view_location = (0, -4, 9)
                    space.region_3d.view_distance = 82
                    space.region_3d.view_rotation = overview.camera.matrix_basis.to_quaternion()
                    space.region_3d.view_perspective = "ORTHO"
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(OUTPUT))
    print(f"Asset collections: {ASSET_NAMES}")
    print(f"Saved library: {OUTPUT}")


if __name__ == "__main__":
    build()
