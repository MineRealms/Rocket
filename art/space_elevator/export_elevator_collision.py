"""Export collision from the solid parts of the editable elevator meshes."""

import json
from pathlib import Path

import bpy
from mathutils import Vector


HERE = Path(__file__).resolve().parent
DESTINATION = (HERE.parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources"
               / "data/immersiveastra/elevator_collision.json")
LAYOUTS = (
    ("space_elevator.blend", "Space Elevator | Live", (
        ("standard_ground", "SE_Ground_Core", "SE Ground Datum", (16, 16, 0)),
        ("standard_orbit", "SE_Orbital_Core", "SE Orbit Datum", (12, 8, 0)),
    )),
    ("heavy_space_elevator.blend", "Heavy Space Elevator | Live", (
        ("heavy_ground", "HE_Ground", "Heavy Ground Datum", (0, 0, 0)),
        ("heavy_orbit", "HE_Orbit", "Heavy Orbital Datum", (0, 0, 0)),
    )),
)
# These authored faces sit on the Minecraft block envelope. Keeping its real
# blocks authoritative preserves removable casings, duct openings, and ports.
BLOCK_WALL_COLLECTIONS = {"SE_Ground_Replaceable_Hatches", "SE_Orbital_Replaceable_Hatches"}
BLOCK_WALL_NAMES = ("L2 inner wall", "L2 modular room partition", "L2 right-angle corner pressure return",
                    "L2 construction grid", "L2 flat deck", "L2 pressure roof", "L2 lower bevel inward wall",
                    "L3 straight inside pressure wall", "L3 structural header",
                    "L3 grand hall deck", "L3 build grid", "L3 removable ceiling", "Orbital underslung ",
                    "Suspended berth deck", "Shared lateral suspended bridge", "L3 traffic bridge deck")


def game(v):
    return [round(v.x, 7), round(v.z, 7), round(v.y, 7)]


def block_wall(obj):
    return (obj.get("role") in {"floor_inlay", "replaceable_control_interface", "native_structure"}
            or any(group.name in BLOCK_WALL_COLLECTIONS for group in obj.users_collection)
            or obj.name.startswith(BLOCK_WALL_NAMES)
            or obj.name.split(" ")[0] in {"South", "North", "West", "East", "Inner"} and " shell " in obj.name)


def box(mesh, vertices):
    if len(vertices) != 8:
        return None
    adjacent = [sum(edge.vertices) for edge in mesh.edges if 0 in edge.vertices]
    if len(adjacent) != 3:
        return None
    edges = [vertices[index] - vertices[0] for index in adjacent]
    axes = [edge.normalized() for edge in edges]
    if any(abs(axes[a].dot(axes[b])) > 1e-5 for a, b in ((0, 1), (0, 2), (1, 2))):
        return None
    corners = [vertices[0] + edges[0] * x + edges[1] * y + edges[2] * z
               for x in (0, 1) for y in (0, 1) for z in (0, 1)]
    if not all(any((point - corner).length < .0002 for point in vertices) for corner in corners):
        return None
    center = sum(vertices, Vector()) / 8
    return {"center": game(center), "half": [round(edge.length / 2, 7) for edge in edges],
            "axes": [game(axis) for axis in axes]}


def collect(objects, origin, local_asset=False):
    boxes, surfaces = [], []
    for obj in objects:
        proxy = obj.get("role") == "collision_aabb"
        if obj.type != "MESH" or block_wall(obj) or (not proxy and sorted(obj.dimensions)[1] < .125):
            continue
        transform = obj.matrix_basis if (proxy or local_asset) and obj.parent is None else obj.matrix_world
        vertices = [transform @ v.co - origin for v in obj.data.vertices]
        fitted = box(obj.data, vertices)
        if fitted is not None:
            # Skip painted stripes, status lights, and other sub-block skins.
            if min(fitted["half"]) >= 1 / 32:
                boxes.append({"mesh": obj.name, **fitted})
            continue
        obj.data.calc_loop_triangles()
        triangles = []
        for triangle in obj.data.loop_triangles:
            a, b, c = triangle.vertices
            if (vertices[b] - vertices[a]).cross(vertices[c] - vertices[a]).length_squared > 1e-10:
                triangles.extend((a, b, c))
        if triangles:
            surfaces.append({"mesh": obj.name, "vertices": [game(v) for v in vertices], "indices": triangles})
    return {"boxes": boxes, "surfaces": surfaces}


def main():
    payload = {}
    for filename, scene_name, terminals in LAYOUTS:
        bpy.ops.wm.open_mainfile(filepath=str(HERE / filename))
        bpy.context.window.scene = bpy.data.scenes[scene_name]
        bpy.context.view_layer.update()
        for key, collection, marker, offset in terminals:
            origin = bpy.data.objects[marker].matrix_world.translation + Vector(offset)
            scene_objects = bpy.data.collections[collection].all_objects
            geometry = collect(sorted(scene_objects, key=lambda obj: obj.name), origin)
            payload[key] = geometry
            print(f"{key}: {len(geometry['boxes'])} solids, "
                  f"{sum(len(mesh['indices']) // 3 for mesh in geometry['surfaces'])} triangles")
    for family, filename, prefix in (
            ("standard", "transport_and_modules.blend", "SE_Pod_"),
            ("heavy", "heavy_transport_and_modules.blend", "SE_Heavy_Pod_")):
        bpy.ops.wm.open_mainfile(filepath=str(HERE / filename))
        bpy.context.view_layer.update()
        for kind in ("Passenger", "Cargo"):
            objects = bpy.data.collections[prefix + kind].all_objects
            proxies = [obj for obj in objects if obj.get("role") == "collision_aabb"]
            geometry = collect(sorted(proxies, key=lambda obj: obj.name), Vector())
            if not geometry["boxes"]:
                raise ValueError(f"Missing authored collision shell for {family} {kind}")
            payload[f"{family}_pod_{kind.lower()}"] = geometry
            print(f"{family} {kind}: {len(geometry['boxes'])} cabin solids")
        prefix = prefix.removesuffix("Pod_")
        cables = bpy.data.collections[prefix + "Cable_32m"].all_objects
        payload[f"{family}_cable"] = collect([obj for obj in cables if obj.get("role") == "collision_aabb"], Vector(), True)
        addons = ["Module_Assembly", "Module_Extraction", "Module_Mining"]
        if family == "heavy":
            addons.extend(("Drive_I", "Drive_II", "Drive_III", "Drive_IV"))
        for name in addons:
            objects = bpy.data.collections[prefix + name].all_objects
            visible = sorted((obj for obj in objects if not obj.hide_render and obj.get("role") != "collision_aabb"),
                             key=lambda obj: obj.name)
            payload[f"{family}_{name.lower()}"] = collect(visible, Vector(), True)
    DESTINATION.write_text(json.dumps(payload, separators=(",", ":")) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
