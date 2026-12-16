"""Blender background preview of the in-game cuboids. Pass an output directory after --."""
import json
import sys
from pathlib import Path

import bpy
from mathutils import Vector

if not bpy.app.background:
    raise RuntimeError("Run this script in an isolated Blender background process")

args = sys.argv[sys.argv.index("--") + 1:]
dest = Path(args[0]).resolve()
laser = "--solar" in args[1:]
name_base = "solar_collector" if laser else "aurora"
dest.mkdir(parents=True, exist_ok=True)
assets = Path(__file__).resolve().parents[1] / "armory/common/src/main/resources/assets/mrarmory/models"
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.engine = "CYCLES"
scene.cycles.samples = 12
scene.cycles.use_denoising = True
scene.render.resolution_x, scene.render.resolution_y = 720, 900
scene.render.resolution_percentage = 100
scene.world = bpy.data.worlds.new("Dusk")
scene.world.color = (.075, .115, .18)
materials = {}


def material(key, color, metal=.3, emission=0):
    mat = bpy.data.materials.new(key)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = (*color, 1)
    bsdf.inputs["Metallic"].default_value = metal
    bsdf.inputs["Roughness"].default_value = .36
    if emission:
        bsdf.inputs["Emission Color"].default_value = (*color, 1)
        bsdf.inputs["Emission Strength"].default_value = emission
    materials[key] = mat


material("white", (.73, .77, .78))
material("silver", (.48, .55, .63), .75)
material("dark", (.038, .055, .074))
material("black", (.07, .092, .107))
material("teal", (.065, .37, .38))
material("line", (.018, .24, .31))
material("amber", (1, .51, .05))
material("lamp", (.24, 1, .93), .1, 4)
material("blue", (.06, .38, .82), .06, .8)
material("accent", (.65, .29, .16))
material("floor", (.031, .058, .086), .55)


def unwrap(obj, part):
    # Minecraft x/y/z -> Blender x/-z/y. Orient side faces as viewed from outside.
    mapping = {
        (1, 0, 0): ("east", 1, 2, 1, -1),
        (-1, 0, 0): ("west", 1, 2, -1, -1),
        (0, 1, 0): ("north", 0, 2, -1, -1),
        (0, -1, 0): ("south", 0, 2, 1, -1),
        (0, 0, 1): ("up", 0, 1, 1, -1),
        (0, 0, -1): ("down", 0, 1, 1, 1),
    }
    mesh = obj.data
    for face in mesh.polygons:
        side, i, j, us, vs = mapping[tuple(round(n) for n in face.normal)]
        u, v, end_u, end_v = part["faces"][side]["uv"]
        for idx in face.loop_indices:
            p = mesh.vertices[mesh.loops[idx].vertex_index].co
            mesh.uv_layers.active.data[idx].uv = (
                (u if p[i]*us < 0 else end_u)/16,
                1-(v if p[j]*vs < 0 else end_v)/16)


if laser:
    atlas = bpy.data.images.load(str(assets.parent / "textures/block/optics.png"))
    atlas.pack()
    for key in ("white","silver","dark","black","teal","line","amber","lamp","blue","accent"):
        mat = materials[key].copy()
        materials["paint_" + key] = mat
        tree = mat.node_tree
        bs = tree.nodes.get("Principled BSDF")
        tex = tree.nodes.new("ShaderNodeTexImage")
        tex.image = atlas
        tex.interpolation = "Closest"
        tree.links.new(tex.outputs["Color"], bs.inputs["Base Color"])
        tree.links.new(tex.outputs["Color"], bs.inputs["Emission Color"])


def box(center, size, key):
    bpy.ops.mesh.primitive_cube_add(size=1, location=center)
    obj = bpy.context.object
    obj.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.data.materials.append(materials[key])
    bevel = obj.modifiers.new("Edge", "BEVEL")
    bevel.width = min(.008, min(size) * .12)
    bevel.segments = 2
    return obj


models = [("block/solar_collector", 1, .5)] if laser else [("block/aurora_pad", 1, .5), ("item/aurora_missile", 1.4, 3.1)]
for name, factor, offset in models:
    model = json.loads((assets / (name + ".json")).read_text(encoding="utf-8"))
    group = bpy.data.objects.new(name, None)
    scene.collection.objects.link(group)
    for part in model["elements"]:
        a, b = Vector(part["from"]), Vector(part["to"])
        x, y, z = ((a + b) / 2 - Vector((8, 8, 8))) * (factor / 16)
        w, h, d = (b - a) * (factor / 16)
        key = part["faces"]["up"]["texture"][1:]
        obj = box((x, -z, y + offset), (w, d, h), "paint_" + key if laser else key)
        obj.parent = group
        if laser:
            unwrap(obj, part)

if laser:
    bpy.ops.import_scene.gltf(filepath=str(assets / "solar_crown.glb"))
    for obj in bpy.context.selected_objects:
        if not obj.parent:
            obj.location.z += .725
    bpy.ops.file.pack_all()

box((0, 0, -.16), (200, 200, .25), "floor")
for x in range(-4, 5):
    for y in range(-5, 6):
        box((x, y, -.02), (.99, .99, .04), "black" if x == y == 0 else "floor")
for s in [-1, 1]:
    box((1.5*s, 0, .003), (.012, 9, .004), "teal")
    for i in range(-5, 6):
        box((1.38*s, i*.42, .003), (.15, .02, .004), "amber" if i == 0 else "silver")


def aim(obj, target):
    obj.rotation_euler = (Vector(target) - obj.location).to_track_quat("-Z", "Y").to_euler()


for pos, power, color in [((-4, -3, 7), 800, (.94, .98, 1)), ((2, 3, 6), 850, (.24, .8, 1)),
                          ((5, -2, 4), 390, (1, .7, .42))]:
    bpy.ops.object.light_add(type="AREA", location=pos)
    light = bpy.context.object
    light.data.energy, light.data.color, light.data.size = power, color, 4
    aim(light, (0, 0, .45 if laser else 2.5))
bpy.ops.object.camera_add(location=(7, -11, 7) if laser else (6, -11, 6))
scene.camera = bpy.context.object
scene.camera.data.type = "ORTHO"
scene.camera.data.ortho_scale = 1.94 if laser else 6.4
if laser:
    scene.render.resolution_x, scene.render.resolution_y = 910, 744
aim(scene.camera, (0, 0, .46 if laser else 2.52))
scene.render.filepath = str(dest / f"{name_base}.png")
bpy.ops.wm.save_as_mainfile(filepath=str(dest / f"{name_base}.blend"))
bpy.ops.render.render(write_still=True)
