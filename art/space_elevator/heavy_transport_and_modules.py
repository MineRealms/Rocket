"""Generate the heavy Rocket elevator modules at one Minecraft block per meter."""

from math import pi
from pathlib import Path
import sys

import bpy
from mathutils import Matrix, Vector

DIRECTORY = Path(__file__).resolve().parent
sys.path.insert(0, str(DIRECTORY))
from transport_and_modules import (beam, camera, collection, collider, cube, cylinder,
                                   datum, docking_thruster, instance, link_mesh, lower_pod_profile, material, scene_style,
                                   subdivide_asset, volume)
from heavy_elevator_guide import (LANES as PODS, MAIN_BUNDLE_COLUMNS, RAIL_COLUMNS,
                                  RAIL_CONTACT, RAIL_SPINE, RAIL_WEAR, RAIL_WEAR_SIZE, TRACTION_RIBBON)


OUTPUT = DIRECTORY / "heavy_transport_and_modules.blend"


def finishes():
    return {
        "concrete": material("Heavy | Anchoring concrete", (.138, .152, .133), roughness=.82),
        "frame": material("Heavy | Oxidized black steel", (.046, .067, .081), .66),
        "shell": material("Heavy | Sand-grey pressure armor", (.42, .405, .36), .24),
        "steel": material("Heavy | Machined ribbed steel", (.105, .141, .151), .73),
        "floor": material("Heavy | Traction deck", (.113, .147, .155), .28, .74),
        "rubber": material("Heavy | Pressure gaskets", (.023, .034, .040), .18, .79),
        "red": material("Heavy | Iron-oxide primer", (.208, .066, .046), .40, .59),
        "green": material("Heavy | Oxidized service green", (.072, .157, .115), .43),
        "gold": material("Heavy | Yellow maintenance paint", (.58, .329, .067), .22),
        "copper": material("Heavy | Copper busbars", (.36, .124, .061), .80),
        "glass": material("Heavy | Smoked glazing", (.055, .178, .205), .46, .16),
        "light": material("Heavy | Cool white status lamp", (.47, .83, .95), .05, glow=2.2),
        "violet": material("Heavy | Cryogenic diagnostic", (.29, .27, .85), .1, glow=3.0),
    }


def marking_grid(destination, prefix, xmin, xmax, ymin, ymax, z, finish):
    verts, quads = [], []
    for x in range(xmin, xmax + 1):
        i = len(verts)
        verts.extend(((x - .014, ymin, z), (x + .014, ymin, z),
                      (x + .014, ymax, z), (x - .014, ymax, z)))
        quads.append(tuple(range(i, i + 4)))
    for y in range(ymin, ymax + 1):
        i = len(verts)
        verts.extend(((xmin, y - .014, z), (xmax, y - .014, z),
                      (xmax, y + .014, z), (xmin, y + .014, z)))
        quads.append(tuple(range(i, i + 4)))
    return link_mesh(destination, prefix + " one-meter deck markings", verts, quads, finish)


def placed(local, x, y, yaw):
    v = Matrix.Rotation(yaw, 3, "Z") @ Vector(local)
    return (x + v.x, y + v.y, v.z)


def cable(root, m):
    asset = collection("SE_Heavy_Cable_32m", root)
    asset["repeat_m"] = 32
    visuals, physics, anchors = subdivide_asset(asset, "Heavy Cable")
    ribbon = collection("Primary tension bands", visuals)
    guide = collection("Eight separate rail and traction lines", visuals)
    bus = collection("Armored electrical and fibre runs", visuals)
    joints = collection("Cross braces and inspection saddles", visuals)
    for x in MAIN_BUNDLE_COLUMNS:
        for y in MAIN_BUNDLE_COLUMNS:
            cube(ribbon, "Main black tension ribbon", (x, y, 16), (5.4, 5.4, 32), m["frame"])
            collider(physics, "Primary cable solid", (x - 2.7, y - 2.7, 0),
                     (x + 2.7, y + 2.7, 32))
            for dx, dy in ((-2.2, 0), (2.2, 0), (0, -2.2), (0, 2.2)):
                cube(ribbon, "Continuous redundant load strip", (x + dx, y + dy, 16),
                     (.62 if dx else 3.5, .62 if dy else 3.5, 32), m["steel"])
    for x in (-4, 0, 4):
        for y in (-4, 0, 4):
            cube(bus, "Flat PWR primary bus", (x, y, 16), (1.6, .82, 32), m["copper"])
            cube(bus, "Armored signal enclosure", (x + .88, y, 16), (.22, 1.44, 32), m["green"])
    for z in (4, 12, 20, 28):
        for x in (-11, 11):
            cube(joints, "Primary cross collar", (x, 0, z), (1.4, 23.4, 1.2), m["red"], .12)
        for y in (-11, 11):
            cube(joints, "Primary cross collar", (0, y, z), (23.4, 1.4, 1.2), m["red"], .12)
    for index, (x, y, yaw) in enumerate(PODS, 1):
        line = collection(f"Lane {index:02d}", guide)
        for u in RAIL_COLUMNS:
            p = placed((u, RAIL_SPINE, 16), x, y, yaw)
            obj = cube(line, "Rail spine", p, (1.25, 1.10, 32), m["frame"])
            obj.rotation_euler.z = yaw
            q = placed((u, RAIL_WEAR, 16), x, y, yaw)
            obj = cube(line, "Renewable rail wear face", q, (*RAIL_WEAR_SIZE, 32), m["steel"])
            obj.rotation_euler.z = yaw
            box = cube(physics, "Rail explicit collision", q, (*RAIL_WEAR_SIZE, 32))
            box.rotation_euler.z = yaw
            box["role"] = "collision_aabb"
            box.hide_render = True
        for u, tag, finish in ((0, "Copper traction ribbon", m["copper"]),
                               (-3.25, "Insulated DC bus", m["gold"]),
                               (3.25, "Instrumentation fiber flat", m["green"])):
            obj = cube(line, tag, placed((u, TRACTION_RIBBON, 16), x, y, yaw),
                       (.95 if u == 0 else .33, .9 if u == 0 else .38, 32), finish)
            obj.rotation_euler.z = yaw
        for z in (4, 12, 20, 28):
            outside = placed((0, -11.1, z), x, y, yaw)
            inside = (9 if x > 0 else -9, 9 if y > 0 else -9, z)
            for shift in (-1.65, 1.65):
                normal = placed((shift, -11.1, z), x, y, yaw)
                beam(joints, "Radiating truss upper chord", inside, normal, .91, .76, m["frame"], .079)
                beam(joints, "Radiating diagonal", (inside[0], inside[1], z - 2.15),
                     normal, .59, .57, m["steel"], .055)
            obj = cube(line, "Rail clamp saddle", outside, (13.8, 1.3, 1.0), m["red"], .14)
            obj.rotation_euler.z = yaw
            obj = cube(line, "Track heartbeat", placed((0, -10.39, z), x, y, yaw),
                       (.24, .14, .63), m["light"])
            obj.rotation_euler.z = yaw
        for end, z in (("start", 0), ("end", 32)):
            datum(anchors, f"heavy_lane_{index:02}_{end}", (x, y, z), "protected_track_20m", yaw)
    for z in (0, 32):
        datum(anchors, f"heavy_cable_splice_{z:02}", (0, 0, z), "cable_segment_joint")
    return asset


def cabin_guides(visual, physics, m):
    guides = collection("Rail-contact bogies and traction cassette", visual)
    # The rollers touch the cabin-facing plane of each wear strip. The two keepers
    # run outside its edges so they can pass station rail supports.
    roller_radius = .36
    for x in RAIL_COLUMNS:
        cube(guides, "Bolted rear load spine", (x, -8.96, 12), (1.89, .55, 16.9), m["frame"], .12)
        for z in (4.75, 19.25):
            cube(guides, "Guide bogie mounting flange", (x, -8.94, z), (2.9, .51, 2.95), m["red"], .16)
            cube(guides, "Guide bogie carriage bearing", (x, -9.30, z), (2.55, .66, 2.28), m["frame"], .146)
            collider(physics, "Rigid guide bogie", (x - 1.26, -9.60, z - 1.1), (x + 1.26, -8.99, z + 1.1))
            for height in (z - .58, z + .58):
                roll = cylinder(guides, "Rail contact roller", (x, RAIL_CONTACT + roller_radius, height),
                                roller_radius, 1.54, m["steel"], 16)
                roll.rotation_euler.y = pi / 2
            for direction in (-1, 1):
                side = x + direction * (RAIL_WEAR_SIZE[0] / 2 + .2)
                cube(guides, "Rail keeper jaw", (side, -9.88, z), (.28, 1.0, 1.99), m["frame"], .08)
                cube(guides, "Replaceable keeper pin", (side, -9.94, z + .57), (.34, .48, .4), m["gold"], .05)
            cube(guides, "Bogie stroke indicator", (x, -9.10, z + 1.28), (1.56, .15, .17), m["gold"], .03)
    cube(guides, "Rear traction cassette", (0, -9.68, 12), (3.15, 1.63, 7.9), m["frame"], .22)
    collider(physics, "Traction cassette collision", (-1.55, -10.48, 8.1), (1.55, -8.9, 15.9))
    for z in (9.54, 10.36, 11.18, 12, 12.82, 13.64, 14.46):
        cube(guides, "Traction inductor lamination", (0, -10.48, z), (1.74, .18, .58), m["copper"], .05)
    cube(guides, "Traction disconnect strip", (1.59, -10.05, 12), (.17, .38, 5.8), m["gold"], .03)


def pod(root, m, mode):
    passenger = mode == "Passenger"
    asset = collection("SE_Heavy_Pod_" + mode, root)
    asset["envelope_m"] = (18, 18, 14)
    asset["interior_clear_height_m"] = 10.4
    visual, physics, anchors = subdivide_asset(asset, "Heavy " + mode)
    panels = collection("Pressure shell and exposed steel", visual)
    windows = collection("Observation window belts", visual)
    roof = collection("Removable pod roof", visual)
    doors = collection("Two door leaves | positive Y", visual)
    closed_shapes = collection("Closed pod door proxy", physics)
    thresholds = collection("Construction reference grid", visual)
    lower = ((-9, -9, 0), (9, 9, 2))
    top = ((-9, -9, 22), (9, 9, 24))
    volume(panels, "Octal pod floor cassette", *lower, m["frame"])
    volume(roof, "Solid pressure roof", top[0], (9, 9, 23.92), m["steel"], .36)
    collider(physics, "Floor collision", *lower)
    collider(physics, "Roof collision", *top)
    for side in (-1, 1):
        tres = "port" if side < 0 else "starboard"
        lo, hi = sorted((side * 8.0, side * 9.0))
        skin_lo, skin_hi = sorted((side * 8.0, side * 8.81))
        collider(physics, tres + " pressure wall", (lo, -9, 2), (hi, 9, 22))
        for zl, zh in ((2, 8), (13, 17), (20, 22)):
            volume(panels, tres + " shell block", (skin_lo, -9, zl), (skin_hi, 9, zh), m["shell"])
        for z, height in ((10.50, 5), (18.5, 3)):
            if passenger:
                for y in (-5.75, -2.85, 0, 2.85, 5.75):
                    cube(windows, tres + " deep laminated window", (side * 8.29, y, z),
                         (.25, 2.38, height - .46), m["glass"], .15)
                    for offset in (-1.34, 1.34):
                        cube(windows, "Milled pressure window mullion", (side * 8.50, y + offset, z),
                             (.94, .23, height - .12), m["frame"], .075)
                for wy in (-7.54, 7.54):
                    volume(panels, tres + " corner pressure panel",
                           (skin_lo, wy - 1.45, z - height / 2),
                           (skin_hi, wy + 1.45, z + height / 2), m["shell"], .095)
            else:
                volume(panels, tres + " structural cargo panels",
                       (skin_lo, -9, z - height / 2), (skin_hi, 9, z + height / 2), m["shell"])
                for y in (-6, -3, 0, 3, 6):
                    cube(panels, "Stamped cargo access panel", (side * 8.93, y, z),
                         (.12, 2.55, height - .53), m["steel"], .055)
        for z in (7.55, 15.65):
            cube(panels, "Circumferential armored waist rail", (side * 8.55, 0, z),
                 (.9, 17.7, 1.58), m["red"], .18)
            for y in (-7.55, 7.55):
                cube(panels, "Four corner guide clamp", (side * 8.18, y, z),
                     (1.64, 2.61, 2.11), m["frame"], .21)
                cube(panels, "Clamp shear guard", (side * 8.63, y, z),
                     (.68, 2.67, .44), m["gold"], .11)
    rear = ((-8, -9, 2), (8, -8, 22))
    collider(physics, "Rear blank pressure wall", *rear)
    volume(panels, "Rear bulkhead", *rear, m["shell"])
    cabin_guides(visual, physics, m)
    for lo, hi in (((-8, 8, 2), (-6.7, 9, 22)), ((6.7, 8, 2), (8, 9, 22)),
                   ((-6.7, 8, 2), (-3, 9, 6.9)), ((3, 8, 2), (6.7, 9, 6.9)),
                   ((-6.7, 8, 12), (6.7, 9, 22))):
        volume(panels, "Forward wall outside opening", lo, (hi[0], 8.86, hi[2]), m["shell"])
        collider(physics, "Forward wall", lo, hi)
    collider(physics, "Forward observation glazing", (-6.7, 8, 6.9), (6.7, 8.8, 12))
    for left, right in ((-6.7, -3.05), (-2.83, 2.83), (3.05, 6.7)):
        volume(windows, "Forward flight deck glazing", (left, 8.28, 6.9), (right, 8.52, 12), m["glass"])
    for x in (-6.7, -2.94, 2.94, 6.7):
        cube(windows, "Forward observation mullion", (x, 8.42, 9.45), (.24, .67, 5.16), m["frame"], .05)
    for z in (6.85, 12):
        cube(windows, "Forward observation header", (0, 8.42, z), (13.6, .67, .25), m["frame"], .05)
    for x in (-4.85, 4.85):
        cube(panels, "External dock outer frame", (x, 8.83, 4.25), (3.30, .34, 5.0),
             m["frame"], .12)
        cube(panels, "Anchor-latch caution mark", (x, 8.99, 5.25), (.34, .02, 1.82), m["gold"])
        cube(panels, "Pod identity lamp", (x, 9.003, 6.42), (1.1, .025, .13), m["light"])
    cube(panels, "Door lintel and interlock bar", (0, 8.65, 6.70), (6.02, .61, .32),
         m["frame"], .15)
    for side in (-1, 1):
        x = side * 1.5
        cube(doors, "Pod door lower shell", (x, 8.33, 3.10), (2.97, .33, 2.18), m["steel"], .10)
        cube(doors, "Pod door upper lintel", (x, 8.33, 6.68), (2.97, .33, .61), m["steel"], .09)
        for jamb in (-1.27, 1.27):
            cube(doors, "Pod door window stile", (x+jamb, 8.33, 5.27), (.46, .33, 2.29), m["steel"], .08)
        cube(doors, "Laminated pod door observation panel", (x, 8.36, 5.27), (2.1, .15, 2.21),
             m["glass"], .13)
        cube(doors, "Lower door rebound panel", (x, 8.51, 3.30), (2.33, .10, 1.14),
             m["frame"], .13)
        if not passenger:
            cube(doors, "Cargo jaw protection bar", (x, 8.54, 6.12), (2.42, .17, .22), m["gold"], .06)
        datum(anchors, f"heavy_leaf_{side:+}", (x, 8.33, 4.5), "sliding_door_origin")
    seal = collider(closed_shapes, "Door pressure collision when closed", (-3, 8.15, 2), (3, 8.51, 7))
    seal["when"] = "CLOSED"
    for face in (-1, 1):
        for x in (-6.25, 6.25):
            cube(panels, "Shrouded corner traction catwalk", (x, face * 8.42, 15.0),
                 (2.52, 1.15, 1.1), m["red"], .21)
    for x in (-6.3, 6.3):
        cube(roof, "Recessed roof reinforcement", (x, 0, 23.74), (1.8, 13.4, .52),
             m["frame"], .15)
    marking_grid(thresholds, "Heavy pod", -8, 8, -8, 8, 2.001, m["steel"])
    datum(anchors, "heavy_pod_dock_front", (0, 9, 2), "outward_door_threshold_plus_y")
    datum(anchors, "heavy_pod_mount_top", (0, 0, 24), "suspension_head")
    datum(anchors, "heavy_pod_floor_center", (0, 0, 2), "true_block_room_floor")
    datum(anchors, "heavy_pod_traction_inner", (0, -10.57, 12), "facing_traction_ribbon")
    for side, x in enumerate(RAIL_COLUMNS):
        datum(anchors, f"heavy_guide_contact_{side + 1}", (x, RAIL_CONTACT, 12), "rail_contact_plane")
    lower_pod_profile(asset, 2, .52)
    equipment = collection("Passenger equipment and docking thrusters", visual)
    for x in (-6.5, 6.5):
        docking_thruster(equipment, m, x, 4.8, 1.7)
        cube(equipment, "Side cabin equipment rack", (x, 1.15, 3.45), (1.65, 4.15, 2.9), m["frame"], .14)
        cube(equipment, "Side equipment vents", (x * .866, 1.15, 3.75), (.11, 3.25, 1.13), m["steel"], .045)
    for x in (-2.65, 2.65):
        cube(equipment, "Crew seat pedestal", (x, 1.45, 2.48), (1.28, 1.39, .96), m["steel"], .11)
        cube(equipment, "Crew seat cushion", (x, 1.50, 3.02), (1.35, 1.38, .24), m["rubber"], .12)
        cube(equipment, "Crew seat back", (x, .86, 3.68), (1.26, .31, 1.51), m["rubber"], .11)
    cube(equipment, "Forward cabin flight console", (0, 6.64, 2.64), (2.55, .91, 1.28), m["frame"], .14)
    cube(equipment, "Operation backlit instruments", (0, 6.184, 3.00), (2.11, .04, .32), m["light"], .025)
    for x in (-4.15, 4.15):
        cube(equipment, "Cabin overhead light spine", (x, .4, 12.29), (.34, 11.8, .13), m["light"], .025)
    return asset


def drive_shell(root, m, key):
    asset = collection("SE_Heavy_Drive_" + key, root)
    asset["replaceable_well_envelope_m"] = (32, 32, 20)
    visual, physics, anchors = subdivide_asset(asset, "Heavy Drive " + key)
    machinery = collection("Drive " + key + " machinery", visual)
    volume(visual, "Common 32m well foundation", (-16, -16, 0), (16, 16, 2), m["concrete"])
    collider(physics, "Replaceable well floor", (-16, -16, 0), (16, 16, 2))
    for x in (-14.65, 14.65):
        for y in (-14.65, 14.65):
            cube(visual, "Well anchor pier", (x, y, 4.6), (2.7, 2.7, 5.2), m["steel"], .25)
            collider(physics, "Corner anchor pier", (x - 1.35, y - 1.35, 2),
                     (x + 1.35, y + 1.35, 7.2))
    for s in (-1, 1):
        cube(visual, "Bolted well edge | X", (0, s * 15.2, 2.6), (29.2, 1.6, 1.2), m["red"], .16)
        cube(visual, "Bolted well edge | Y", (s * 15.2, 0, 2.6), (1.6, 29.2, 1.2), m["red"], .16)
        for t in (-11.5, -7.5, 7.5, 11.5):
            cube(visual, "Recessed footing hazard tab", (t, s * 15.86, 2.65),
                 (1.4, .24, .47), m["gold"], .053)
    for x in (-6, 6):
        cube(visual, "Keyed removable drive skids", (x, 0, 3.5), (8.4, 23, 3.0), m["frame"], .31)
    marking_grid(visual, "Drive service access", -3, 3, -12, 12, 2.002, m["steel"])
    datum(anchors, "heavy_drive_west", (-16, -7, 12), "canonical_ne_track_branch", pi / 2)
    datum(anchors, "heavy_drive_south", (-7, -16, 12), "canonical_ne_track_branch", pi)
    datum(anchors, "heavy_drive_power", (0, 16, 5.5), "well_supply_interface")
    return asset, machinery, anchors


def drive(root, m, key):
    asset, mechanics, anchors = drive_shell(root, m, key)
    if key == "I":
        for x in (-7, 7):
            drum = cylinder(mechanics, "Wound steel station drum", (x, 0, 10.2), 5.24, 7.7, m["copper"], 28)
            drum.rotation_euler.x = pi / 2
            for y in (-2.6, -1.3, 0, 1.3, 2.6):
                tape = cylinder(mechanics, "Drum contact and tension seating band", (x, y, 10.2),
                                5.29, .32, m["steel"], 28)
                tape.rotation_euler.x = pi / 2
            for y in (-3.9, 3.9):
                disc = cylinder(mechanics, "Red exposed drum cheek", (x, y, 10.2), 5.66, .7, m["red"], 24)
                disc.rotation_euler.x = pi / 2
                hub = cylinder(mechanics, "Exposed axle hub", (x, y * 1.1, 10.2), 1.65, 1.4, m["gold"], 16)
                hub.rotation_euler.x = pi / 2
                cube(mechanics, "Cast roller support", (x, y * 1.36, 7), (3.26, 2.15, 7.8), m["frame"], .57)
                beam(mechanics, "Exposed station brake arm", (x - 2.2, y, 7), (x - 4.5, y, 12.7),
                     1.5, 1.1, m["red"], .21)
            datum(anchors, "drum_rotation", (x, 0, 10.2), "near_field_tension_axis")
    elif key == "II":
        for x in (-9.4, -4.5, 4.5, 9.4):
            for y, radius, length, finish in ((-3.6, 1.43, 7.8, m["green"]),
                                              (-7.7, .72, 5.1, m["steel"])):
                rod = cylinder(mechanics, "Horizontal regenerative piston", (x, y, 8.2),
                               radius, length, finish, 18)
                rod.rotation_euler.x = pi / 2
            cube(mechanics, "Front piston frame and holding tang", (x, -10.4, 7.7),
                 (3.22, 1.9, 3.72), m["gold"], .27)
            cylinder(mechanics, "Gas charged buffer canister", (x, 5, 8.2), 1.48, 5.4, m["steel"])
        cube(mechanics, "Recuperating brake manifolds", (0, 8.9, 7), (24, 6.1, 8.2), m["green"], .44)
        for x in range(-10, 11, 2):
            cube(mechanics, "Green forced cooling radiator fin", (x, 9, 11.4), (1.06, 6.0, .57),
                 m["frame"], .07)
    elif key == "III":
        for x in (-7.7, 7.7):
            cube(mechanics, "Stator comb backpack", (x, 1.5, 11.6), (4.2, 17.0, 16.3),
                 m["frame"], .38)
            for z in (5, 7, 9, 11, 13, 15, 17, 19):
                vx = x - (1.0 if x > 0 else -1.0)
                cube(mechanics, "Segmented copper stator tooth", (vx, -1.65, z), (6, 14.2, .69),
                     m["copper"], .10)
                cube(mechanics, "Energized cyan coil marker", (vx, -8.73, z), (3.8, .14, .15), m["light"])
            for y in (-6.5, 7.8):
                cube(mechanics, "Outer graphite stator cover", (x, y, 12.1), (4.56, 1.7, 14.8),
                     m["steel"], .26)
    else:
        for x in (-8, 8):
            for dx in (-3.1, 3.1):
                cube(mechanics, "Black-red cold frame pillar", (x + dx, 1.4, 12.2),
                     (1.11, 14.8, 14.5), m["red"], .25)
                cube(mechanics, "Vacuum jacket face", (x + dx, 1.4, 11.9),
                     (1.6, 15.85, 10.7), m["shell"], .34)
            cube(mechanics, "Twin gate cryostat top", (x, 1.4, 18.1), (8.31, 16, 2.7),
                 m["shell"], .38)
            cube(mechanics, "Insulated purple guide throat", (x, 1.4, 12.5), (2.4, 13.9, 12.1),
                 m["frame"], .29)
            for z in (8.4, 10.8, 13.2, 15.6):
                cube(mechanics, "Superconducting violet diagnostic", (x, -6.59, z),
                     (3.5, .19, .12), m["violet"])
        cube(mechanics, "Cryogenic controller backplane", (0, 10.3, 8.7), (25.8, 4.1, 8.5),
             m["steel"], .37)
    return asset


def workshop(root, m, key):
    asset = collection("SE_Heavy_Module_" + key, root)
    asset["interior_shell_m"] = (36, 38, 20)
    asset["station_bay_clear_m"] = (10, 8)
    visual, physics, anchors = subdivide_asset(asset, "Heavy " + key)
    equipment = collection(key + " process machines", visual)
    covering = collection(key + " outer roof and envelope", visual)
    frame = collection(key + " true grid shell", visual)
    trim = collection(key + " hatch fascia and lights", visual)
    structure = (
        ("Industrial cassette base", (-20, 0, 0), (20, 42, 2)),
        ("Ceiling | live service roof", (-20, 0, 22), (20, 42, 24)),
        ("Port pressure wall", (-20, 0, 2), (-18, 42, 22)),
        ("Starboard pressure wall", (18, 0, 2), (20, 42, 22)),
        ("Backward utility wall", (-18, 40, 2), (18, 42, 22)),
        ("Forward port wing", (-18, 0, 2), (-5, 2, 22)),
        ("Forward starboard wing", (5, 0, 2), (18, 2, 22)),
        ("Forward dock transom", (-5, 0, 10), (5, 2, 22)),
    )
    for name, lo, hi in structure:
        volume(covering if name.startswith("Ceiling") else frame, name, lo, hi, m["frame"])
        collider(physics, name, lo, hi)
    marking_grid(visual, key + " service apron", -18, 18, 2, 13, 2.002, m["steel"])
    for x in (-10.75, 10.75):
        cube(trim, "Flush front breastplate", (x, .1, 9), (9, .29, 9), m["shell"], .23)
        for z in (7, 8, 9, 10):
            cube(trim, "Dock side ventilation blade", (x, -.060, z), (5.9, .095, .42),
                 m["steel"], .06)
    for x in (-5.75, 5.75):
        cube(trim, "Universal 10m cargo door frame", (x, .18, 6.15), (1.43, .63, 8.3),
             m["steel"], .21)
        cube(trim, "Bay open status bar", (x, -.17, 5.2), (.27, .06, 3.44), m["light"])
    cube(trim, "Universal dock overhead beam", (0, .05, 11.05), (12.55, .37, 1.8),
         m["shell"], .23)
    for x in (-20.12, 20.12):
        side = -1 if x < 0 else 1
        for y in (4.0, 12.4, 20.8, 29.2, 37.6):
            cube(trim, "Bay rib and armor tile", (x, y, 14.2), (.34, 7.87, 11.4), m["shell"], .20)
            cube(trim, "External line harness impact rail", (x, y, 7.3), (.53, 7.87, .60),
                 m["red"], .10)
            beam(trim, "Machine wall structural riser", (x, y + 3.8, 3.1),
                 (x, y + 3.8, 21.6), .51, .72, m["steel"])
        for y in range(3, 13):
            for z in range(3, 9):
                hatch = datum(anchors, f"workshop_hatch_{side:+}_{y:02}_{z:02}",
                              (side * 19.5, y + .5, z + .5), "square_1m_side_hatch",
                              side * pi / 2)
                hatch["inside_face"] = side * 18.0
                hatch["outside_face"] = side * 20.0
        for yh in (5.5, 7.5, 9.5, 11.5):
            for face in (18, 20.31):
                cube(trim, "Detachable hatch sample main face", (side * face, yh, 5.5),
                     (.065, .89, .89), m["frame"], .047)
                cube(trim, "Hatch telemetry band", (side * (face + .04), yh, 5.73),
                     (.016, .66, .08), m["gold"])
    for y in (4.2, 12.6, 21.0, 29.4, 37.8):
        cube(covering, "Roof cassette and blanket", (0, y, 24.51), (38.1, 8.1, 1.02),
             m["shell"], .28)
    datum(anchors, "heavy_station_bay", (0, 0, 2), "universal_10m_by_8m_dock")
    datum(anchors, "heavy_room_floor", (0, 6, 2), "true_block_room_plane")
    if key == "Assembly":
        for x in (-11.0, 11.0):
            for y in (17, 32):
                volume(equipment, "Assembly cradle", (x - 5.3, y - 5, 2),
                       (x + 5.3, y + 5, 3.6), m["steel"], .25)
                base, mid, tip = (x, y, 8), (x * .67, y - 1.8, 15.7), (x * .31, y, 9)
                cylinder(equipment, "Carrier rotation drum", (x, y, 5.4), 2.69, 3.8, m["frame"])
                for a, b in ((base, mid), (mid, tip)):
                    beam(equipment, "Robot manipulator arm", a, b, 1.88, 2.0, m["gold"], .27)
                cube(equipment, "Replaceable high-pressure end effector", tip, (2.1, 1.55, 1.63),
                     m["steel"], .24)
            cube(covering, "Roof gantry", (x, 26.72, 27.25), (1.0, 17.55, 3.5), m["frame"], .25)
        cube(covering, "Suspended assembly gantry travel bar", (0, 27.2, 29.4), (25.4, 2.9, 1.07),
             m["gold"], .24)
    elif key == "Extraction":
        for x in (-10, 10):
            for y in (19, 32):
                cylinder(equipment, "Expansion and buffering tank", (x, y, 8.9), 4.8, 11.9, m["green"], 24)
                for z in (4.5, 9, 14):
                    cylinder(equipment, "Structural tanker collar", (x, y, z), 4.91, .88, m["steel"], 24)
                cube(equipment, "High pressure warning and valve inlet", (x, y - 4.76, 9.08),
                     (1.45, .47, 1.48), m["gold"], .086)
            for y in (20, 23, 26, 29, 32, 35):
                cube(covering, "Exterior radiator baffle", (x, y, 26), (9.2, .72, 2.2), m["steel"], .15)
        beam(covering, "Extraction berth coupler boom", (0, 37, 26), (0, 45.5, 29.9),
             2.23, 2.68, m["gold"], .26)
        socket = cylinder(covering, "Universal extraction coupler", (0, 45.9, 29.9), 2.23, 2.47, m["frame"])
        socket.rotation_euler.x = pi / 2
    else:
        for y in (18.8, 32.0):
            cube(equipment, "Miner heavy shaker and sort classifier", (9.6, y, 5.65), (12, 8.9, 7.30),
                 m["frame"], .36)
            for x in (6, 8, 10, 12, 14):
                cube(equipment, "Angled crusher tooth bar", (x, y, 9.6), (.81, 6.72, 1.53),
                     m["gold"], .12)
            cube(equipment, "Ore unloading skid platform", (-9, y, 3.16), (12.9, 9, 2.31),
                 m["steel"], .29)
        for x in (-8.2, 8.2):
            cube(covering, "Drone capture gantry guides", (x, 25, 27.6), (1.4, 24, 2.5),
                 m["frame"], .29)
        for y in (17.5, 31.5):
            cube(covering, "External maintenance drone cradle", (0, y, 25.73), (15.2, 7.9, 1.38),
                 m["gold"], .19)
            cube(covering, "Docked autonomous ore retrieval drone", (0, y, 27.18),
                 (6.33, 5.83, 2.15), m["steel"], .37)
            for x in (-4, 4):
                cube(covering, "Mining drone thruster arm", (x, y, 27.05), (2.76, 4.23, 1.37),
                     m["frame"], .29)
    return asset


def share_visible(scene, asset, offset, include, angle=0.0):
    shared = collection(asset.name + "_Cutaway_Preview")
    base = next(child for child in asset.children if child.name.endswith("_Visual"))
    for obj in base.all_objects:
        if obj.type == "MESH" and include(obj):
            shared.objects.link(obj)
    instance(scene, shared, asset.name + " cutaway", offset, angle)


def build():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    principal = bpy.context.scene
    principal.name = "Heavy Elevator Assets | Transport"
    drive_gallery = bpy.data.scenes.new("Heavy Elevator Assets | Drive Wells")
    workshop_gallery = bpy.data.scenes.new("Heavy Elevator Assets | Industrial Modules")
    cutaways = bpy.data.scenes.new("Heavy Elevator Assets | Walkable Interiors")
    sources = bpy.data.scenes.new("Heavy Elevator Assets | Local Origins")
    for scene in (principal, drive_gallery, workshop_gallery, cutaways, sources):
        scene_style(scene)
    root = collection("SE_Heavy_Transport_Industry_Assets", sources.collection)
    m = finishes()
    shaft, passenger, cargo = (cable(root, m), pod(root, m, "Passenger"), pod(root, m, "Cargo"))
    drives = [drive(root, m, key) for key in ("I", "II", "III", "IV")]
    stations = [workshop(root, m, key) for key in ("Assembly", "Extraction", "Mining")]
    for start in (0, 32):
        instance(principal, shaft, f"Standard rail segment {start:02}", (0, 0, start))
    for index, (x, y, yaw) in enumerate(PODS):
        template = passenger if index % 2 == 0 else cargo
        instance(principal, template, f"Heavy pod {index + 1}", (x, y, 9 + index % 3 * 9), yaw)
    principal.camera = camera(principal, "Eight Heavy Pods and Cable Cross Section", (140, -155, 132),
                              (0, 0, 28), 164)
    for index, asset in enumerate(drives):
        instance(drive_gallery, asset, asset.name, (42 * (index % 2 - .5), 42 * (index // 2 - .5), 0))
    drive_gallery.camera = camera(drive_gallery, "Four Drive Upgrades", (100, -140, 126),
                                  (0, 0, 6), 130)
    for x, asset in zip((-49, 0, 49), stations):
        instance(workshop_gallery, asset, asset.name, (x, 0, 0))
        share_visible(cutaways, asset, (x, 0, 0), lambda o: all(
            not group.name.endswith("outer roof and envelope") for group in o.users_collection))
    workshop_gallery.camera = camera(workshop_gallery, "Three Orbital Industry Modules", (95, -168, 122),
                                     (0, 20, 9), 170)
    share_visible(cutaways, passenger, (-15, -21, 0), lambda o: "roof" not in o.name.lower(), pi)
    share_visible(cutaways, cargo, (15, -21, 0), lambda o: "roof" not in o.name.lower(), pi)
    cutaways.camera = camera(cutaways, "One Meter Room Grids", (79, -155, 175), (0, 12, 6), 176)
    for workspace in bpy.data.workspaces:
        for screen in workspace.screens:
            for area in screen.areas:
                if area.type == "VIEW_3D":
                    space = area.spaces.active
                    space.clip_end = 2000
                    space.shading.color_type = "MATERIAL"
                    space.overlay.show_extras = False
                    space.region_3d.view_location = (0, 0, 28)
                    space.region_3d.view_distance = 153
                    space.region_3d.view_rotation = principal.camera.rotation_euler.to_quaternion()
                    space.region_3d.view_perspective = "ORTHO"
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(OUTPUT))
    print(f"Saved 10 editable asset collections to {OUTPUT}")


if __name__ == "__main__":
    build()
