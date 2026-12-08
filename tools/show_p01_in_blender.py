"""Append the P-01 review lineup to a new scene in the current Blender session.

Run from Blender's Python Console; all existing scenes and objects are retained.
"""
from pathlib import Path
import math

import bpy
from mathutils import Vector

SOURCE = Path(__file__).resolve().parents[1] / "art/spacecraft/proto/p01_proto.blend"


def main():
    scene = bpy.data.scenes.new("Immersive Astra - P01 HV review")
    scene["source_blend"] = str(SOURCE)
    scene["technology_tier"] = "HV"
    scene["review_order"] = "Left: assembled P01/LP0; center: separated parts; right: standalone LP0"
    with bpy.data.libraries.load(str(SOURCE), link=False) as (available, loaded):
        loaded.collections = [name for name in available.collections if name.startswith(("p01_", "lp0_"))]
    source_parts = {collection.name.split(".")[0]: collection for collection in loaded.collections}
    bpy.context.window.scene = scene
    groups = {}
    for name in ("01 - P01 assembled", "02 - P01 separation and recovery", "03 - LP0 launch pad"):
        collection = bpy.data.collections.new(name)
        scene.collection.children.link(collection)
        groups[name[:2]] = collection

    def copy_part(collection, destination, offset, visible=True):
        copies = {}
        for source in collection.objects:
            obj = source.copy()
            obj.animation_data_clear()
            destination.objects.link(obj)
            obj.hide_render = not visible
            copies[source] = obj
        for source, obj in copies.items():
            obj.parent = copies.get(source.parent)
            obj.matrix_parent_inverse = source.matrix_parent_inverse.copy()
            obj.matrix_basis = source.matrix_basis.copy()
            if obj.parent is None:
                obj.location += Vector(offset)
        return list(copies.values())

    all_objects = []
    for part, collection in source_parts.items():
        if part != "p01_recovery_parachute":
            all_objects += copy_part(collection, groups["01"], (0, 0, 0))
        if part.startswith("p01_"):
            # Shift the upper parts sideways while retaining closed mating faces for inspection.
            spread = {"p01_propulsion": -4.2, "p01_tank": 0, "p01_interstage": 3.6,
                      "p01_instrument_return": 6.2, "p01_parachute_cover": 9,
                      "p01_recovery_parachute": 6.2}[part]
            dz = 2.2 if part == "p01_recovery_parachute" else 0
            all_objects += copy_part(collection, groups["02"], (18 + spread, 0, dz))
        else:
            all_objects += copy_part(collection, groups["03"], (39, 0, 0))

    def label(text, x):
        data = bpy.data.curves.new(text, "FONT")
        data.body = text
        data.size = .85
        data.align_x = "CENTER"
        data.extrude = .006
        obj = bpy.data.objects.new(text, data)
        scene.collection.objects.link(obj)
        obj.location = (x, -6, .05)

    label("P-01 + LP-0 / HV", 0)
    label("SEPARATION + RECOVERY", 21)
    label("LP-0 / HV", 39)
    scene.world = bpy.data.worlds.new("Astra review neutral studio")
    scene.world.use_nodes = True
    scene.world.node_tree.nodes["Background"].inputs["Color"].default_value = (.18, .22, .25, 1)
    scene.world.node_tree.nodes["Background"].inputs["Strength"].default_value = .7
    scene.frame_set(1)
    bpy.context.view_layer.update()
    for obj in all_objects:
        obj.hide_set(False)
        obj.select_set(obj.type == "MESH")

    # Restore the console area to a viewport, then frame this scene without changing old scenes.
    if bpy.context.area and bpy.context.area.type == "CONSOLE":
        bpy.context.area.type = "VIEW_3D"
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                space = area.spaces.active
                space.shading.type = "MATERIAL"
                space.shading.studiolight_rotate_z = math.radians(35)
                space.overlay.show_extras = False
                space.clip_end = 2000
                space.region_3d.view_perspective = "ORTHO"
                space.region_3d.view_location = (18, 0, 10)
                space.region_3d.view_distance = 55
                space.region_3d.view_rotation = (Vector((0, -1, .36)).to_track_quat("Z", "Y"))
    print("P01_REVIEW_READY: new scene, original scenes preserved, three groups arranged left to right")


if __name__ == "__main__":
    main()
