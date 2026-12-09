"""Attach the linked asset collections to the live station assembly."""

from math import pi
from pathlib import Path

import bpy
from mathutils import Vector


ASSET_NAMES = (
    "SE_Cable_32m",
    "SE_Pod_Passenger",
    "SE_Pod_Cargo",
    "SE_Module_Assembly",
    "SE_Module_Extraction",
    "SE_Module_Mining",
)


def assemble(library_path):
    scene = bpy.data.scenes["Space Elevator | Live"]
    if bpy.context.window.scene != scene:
        bpy.context.window.scene = scene

    preview_name = "SE_Connected_System"
    previous = scene.collection.children.get(preview_name)
    if previous is not None:
        for obj in list(previous.objects):
            bpy.data.objects.remove(obj, do_unlink=True)
        bpy.data.collections.remove(previous)
    preview = bpy.data.collections.new(preview_name)
    scene.collection.children.link(preview)

    with bpy.data.libraries.load(str(library_path), link=False) as (source, imported):
        missing = set(ASSET_NAMES) - set(source.collections)
        if missing:
            raise ValueError(f"Asset library misses {sorted(missing)}")
        imported.collections = list(ASSET_NAMES)
    assets = dict(zip(ASSET_NAMES, imported.collections))

    def place(name, asset, location, angle=0):
        preview_object = bpy.data.objects.new(name, None)
        preview.objects.link(preview_object)
        preview_object.instance_type = "COLLECTION"
        preview_object.instance_collection = assets[asset]
        preview_object.location = location
        preview_object.rotation_euler.z = angle
        return preview_object

    bpy.context.view_layer.update()

    def point(name):
        return bpy.data.objects[name].matrix_world.translation.copy()

    ground_joint = point("SE Ground Tether Joint")
    orbit_joint = point("SE Orbit Tether Joint")
    for section in range(-3, 1):
        location = ground_joint + Vector((0, 0, 32 * section))
        place(f"Ground tether segment {section + 4}", "SE_Cable_32m", location)
    for index in range(2):
        location = orbit_joint - Vector((0, 0, 32 * (index + 1)))
        place(f"Orbital tether segment {index + 1}", "SE_Cable_32m", location)

    for dock, asset, angle in (
        ("bay_east", "SE_Module_Assembly", -pi / 2),
        ("bay_west", "SE_Module_Extraction", pi / 2),
        ("bay_north", "SE_Module_Mining", 0),
    ):
        # The module portal datum sits 1 m above its collection origin.
        place(f"Installed | {asset.removeprefix('SE_Module_')}", asset, point(dock) - Vector((0, 0, 1)), angle)

    for index in range(1, 9):
        spot = point(f"SE Orbit Cabin Dock {index:02}")
        vehicle = "SE_Pod_Passenger" if index % 2 else "SE_Pod_Cargo"
        place(f"Orbital dock car {index:02}", vehicle, spot, pi if spot.y < orbit_joint.y else 0)
    for index, vehicle in ((2, "SE_Pod_Cargo"), (7, "SE_Pod_Passenger")):
        spot = point(f"SE Ground Cabin Dock {index:02}")
        place(f"Ground dock car {index:02}", vehicle, spot, pi if spot.y < ground_joint.y else 0)

    preview["description"] = "Disconnected demonstration offsets, aligned local station interfaces"
    preview["operating_lanes"] = 8
    for area in bpy.context.screen.areas:
        if area.type != "VIEW_3D":
            continue
        view = area.spaces.active
        view.overlay.show_extras = False
        view.region_3d.view_location = (26, 2, 2)
        view.region_3d.view_distance = 101
        view.region_3d.view_rotation = Vector((-55, 63, -52)).to_track_quat("-Z", "Y")
    bpy.context.view_layer.update()
    print(f"{scene.name}: connected {len(preview.objects)} assembly instances")


if __name__ == "__main__":
    assemble(Path(__file__).with_name("transport_and_modules.blend"))
