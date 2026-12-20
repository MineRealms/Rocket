"""Run in Blender background mode to regenerate the mining rig source and game meshes."""

from pathlib import Path
from math import pi
import bpy
from mathutils import Vector


ROOT = Path(__file__).resolve().parents[2]
SOURCE = Path(__file__).resolve().parent
ASSETS = ROOT / 'forge/src/main/resources/assets/immersiveastra/mining'
RIGS = [('ev', 5, 5, (0.92, 0.41, 0.08)), ('iv', 15, 7, (0.16, 0.62, 0.77)),
        ('luv', 25, 9, (0.64, 0.24, 0.82)), ('zpm', 35, 13, (0.50, 0.72, 0.23)),
        ('uv', 35, 15, (0.12, 0.78, 0.70))]


def material(name, color, metal=0.45, roughness=0.37):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*color, 1)
    mat.use_nodes = True
    surface = next(node for node in mat.node_tree.nodes if node.type == 'BSDF_PRINCIPLED')
    surface.inputs['Base Color'].default_value = (*color, 1)
    surface.inputs['Metallic'].default_value = metal
    surface.inputs['Roughness'].default_value = roughness
    return mat


def point(x, depth, height):
    # The Assimp renderer's north-facing datum places the rig behind its controller along Blender +Y.
    return Vector((x, depth, height))


def finish(obj, name, paint):
    obj.name = name
    obj.data.materials.append(paint)
    return obj


def box(name, x, depth, y, width, length, height, paint):
    bpy.ops.mesh.primitive_cube_add(size=1, location=point(x, depth, y))
    obj = finish(bpy.context.object, name, paint)
    obj.scale = (width, length, height)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    return obj


def bore(name, start, end, radius, paint, sides=12):
    a, b = point(*start), point(*end)
    direction = b - a
    bpy.ops.mesh.primitive_cylinder_add(vertices=sides, radius=radius, depth=direction.length, location=(a + b) / 2)
    obj = finish(bpy.context.object, name, paint)
    obj.rotation_euler = direction.to_track_quat('Z', 'Y').to_euler()
    return obj


def build_rig(tier, width, height, accent_color, index):
    mid = width // 2
    span = mid - 0.6
    accent = material(f'{tier.upper()} oxide enamel', accent_color, 0.23)
    upright = 0.27 + index * 0.13
    working = 2.9 + index * 1.12

    # A compact drive at EV becomes a guided twin-rail gantry at the later tiers.
    for side in (-1, 1):
        x = span * side
        box('Sled rail', x, mid, 1.24, upright * 1.4, width - 2.7, 0.22, dark)
        for d in (mid * 0.54, width - 1.45):
            box('Reinforced footing', x, d, 1.49, 0.82 + index * 0.3, 0.74 + index * 0.22, 0.42, accent)
            box('Vertical gantry member', x, d, (height + 1.8) / 2, upright, upright, height - 1.8, steel)
        box('Gantry head rail', x, mid, height + 0.06, upright * 1.6, width - 2.1, 0.24 + index * 0.09, steel)
        for stripe in range(2 + index):
            d = mid + (stripe - index / 2) * (0.32 + 0.09 * index)
            marker = box('Safety stripe', side * (upright + 0.52), d, working - 0.42, 0.34, 0.08, 0.08, hazard)
            marker.rotation_euler[2] = side * pi / 8

    box('Travel crossbeam', 0, mid, height - 0.19, width - 1.3, 0.62 + index * 0.2, 0.52 + index * 0.17, accent)
    box('Recessed drive deck', 0, mid, working, 1.45 + index * 0.69, 1.58 + index * 0.85, 0.68 + index * 0.21, dark)
    box('Drive bonnet', 0, mid, working + 0.44, 1.28 + index * 0.62, 1.3 + index * 0.75, 0.32, accent)
    bore('Rotary head sleeve', (0, mid, 2.45), (0, mid, working + 0.35), 0.41 + index * 0.16, steel, 16)
    bore('Hydraulic feed', (0, mid, working + 0.36), (0, mid, height - 0.38), 0.19 + index * 0.07, chrome)
    for ring in range(3 + index):
        base = 1.62 + ring * (0.18 + index * 0.055)
        radius = (0.32 + 0.11 * index) * (0.55 + 0.45 * (ring / (2 + index)))
        bore('Replaceable cutter ring', (0, mid, base), (0, mid, base + 0.12), radius, hazard if ring % 2 else chrome, 10)

    # The hatches are in the first row of the physical GT shape. Services sit behind that row.
    for side in (-1, 1):
        if index == 0:
            continue
        x = side * mid * 0.61
        if tier == 'uv':
            # Pair the low-pressure separators with a separate cryogenic intake on each side.
            for depth in (mid - 5.5, mid - 2.5):
                box('Cryostat skid', x, depth, 1.7, 2.6, 2.45, 0.48, dark)
                bore('Vapour reservoir', (x, depth, 1.9), (x, depth, 6.1), 1.05, chrome, 16)
                for z in (2.35, 5.4):
                    bore('Insulation cuff', (x, depth, z), (x, depth, z + 0.34), 1.12, accent, 16)
                bore('Signal cap', (x, depth, 6.1), (x, depth, 6.35), 0.68, hazard, 12)
                bore('Tap', (x, depth, 4), (side * 6, depth, 4), 0.17, steel)
            bore('Return header', (side * 6, mid - 5.5, 4), (side * 6, mid + 1, 4), 0.19, accent)
            bore('Bypass joint', (side * 6, mid + 1, 4), (side * mid * 0.43, mid + 1, 2.92), 0.18, chrome)
        d = mid + 0.9
        for bank in range(index + 1):
            station = d + bank * (1.05 + index * 0.23)
            box('Mud manifold foundation', x, station, 1.94, 1.43, 1.02, 0.46, dark)
            bore('Pressure separator', (x, station, 2.1), (x, station, 3.45 + index * 0.35), 0.43 + index * 0.1, steel)
            bore('Separator clamp', (x, station, 2.68), (x, station, 2.83), 0.48 + index * 0.1, accent)
            bore('Manifold branch', (x, station, 2.92), (side * mid * 0.43, station, 2.92), 0.105 + index * 0.025, chrome, 8)
        bore('Fluid return rail', (side * mid * 0.43, d - 1.3, 2.92),
             (side * mid * 0.43, d + (index + 1) * (1.05 + index * 0.23), 2.92), 0.15 + index * 0.026, accent, 8)
        if side == 1:
            box('Guarded service gantry', 0, width - 2.3, 4.5 + 0.8 * index, width - 2.5, 0.35, 0.44, steel)
        box('Service path panel', x, mid * 0.46, 1.52, 1.7 + index * 0.3, 2.7 + index, 0.2, accent)


bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.context.preferences.filepaths.save_version = 0
ASSETS.mkdir(parents=True, exist_ok=True)
dark = material('Carbon-coated steel', (0.053, 0.071, 0.092))
steel = material('Shot-blasted alloy', (0.27, 0.34, 0.40))
chrome = material('Hardened bearing steel', (0.55, 0.60, 0.66), 0.62)
hazard = material('High-visibility markings', (0.96, 0.72, 0.16), 0.15)
for index, (tier, width, height, accent) in enumerate(RIGS):
    scene = bpy.context.scene
    collection = bpy.data.collections.new(f'{tier.upper()}  |  {width}×{width} rig')
    scene.collection.children.link(collection)
    existing = set(bpy.data.objects)
    build_rig(tier, width, height, accent, index)
    objects = sorted(set(bpy.data.objects) - existing, key=lambda obj: obj.name)
    bpy.ops.object.select_all(action='DESELECT')
    for obj in objects:
        collection.objects.link(obj)
        for owner in tuple(obj.users_collection):
            if owner != collection:
                owner.objects.unlink(obj)
    paints = {obj.data.materials[0] for obj in objects}
    for paint in sorted(paints, key=lambda mat: mat.name):
        group = [obj for obj in collection.objects if obj.data.materials[0] == paint]
        bpy.ops.object.select_all(action='DESELECT')
        for obj in group:
            obj.select_set(True)
        bpy.context.view_layer.objects.active = group[0]
        bpy.ops.object.join()
        group[0].name = paint.name
    bpy.ops.object.select_all(action='DESELECT')
    for obj in collection.objects:
        obj.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(ASSETS / f'space_miner_{tier}.glb'), export_format='GLB', use_selection=True)
    collection.hide_viewport = index != 0
    collection.hide_render = index != 0

bpy.ops.wm.save_as_mainfile(filepath=str(SOURCE / 'space_mining_rigs.blend'))
