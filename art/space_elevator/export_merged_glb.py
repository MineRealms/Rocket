"""Pack the game-space elevator assets into metre-scale GLBs and a merged Blender scene.

Run with Blender in background mode: --python export_merged_glb.py -- --blend <file>
"""

import argparse
from collections import defaultdict
import json
from math import pi
from pathlib import Path
import sys

import bpy
from mathutils import Vector


ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "forge/src/main/resources/assets/immersiveastra/spacecraft/elevator"


def blender_xyz(game):
    # The GLB export uses (X, Z, -Y) and Assimp reflects GLB Z into Minecraft.
    return game[0], game[2], game[1]


def materials(directory):
    result = {}
    for library in directory.glob("*.mtl"):
        for line in library.read_text().splitlines():
            key, _, data = line.partition(" ")
            if key == "newmtl":
                item = bpy.data.materials.new(data)
                item.use_nodes = True
                item.use_backface_culling = True
                result[data] = item
                nodes = item.node_tree.nodes
                shader = nodes.get("Principled BSDF")
            elif key == "Kd":
                item.diffuse_color = (*map(float, data.split()), 1)
                shader.inputs["Base Color"].default_value = item.diffuse_color
            elif key == "Ks":
                shader.inputs["Metallic"].default_value = float(data.split()[0])
            elif key == "Ns":
                shader.inputs["Roughness"].default_value = max(0, 1 - float(data) / 100)
            elif key == "map_Kd":
                texture = nodes.new("ShaderNodeTexImage")
                texture.image = bpy.data.images.load(str(directory / data), check_existing=True)
                texture.image.pack()
                item.node_tree.links.new(texture.outputs["Color"], shader.inputs["Base Color"])
                item.diffuse_color = (*tuple(texture.image.pixels[:3]), 1)
            elif key == "Ke":
                emission = tuple(map(float, data.split()))
                shader.inputs["Emission Color"].default_value = (*emission, 1)
                shader.inputs["Emission Strength"].default_value = 1
            elif key == "map_Ke":
                radiance = nodes.new("ShaderNodeTexImage")
                radiance.image = bpy.data.images.load(str(directory / data), check_existing=True)
                radiance.image.pack()
                shader.inputs["Emission Strength"].default_value = max(shader.inputs["Emission Color"].default_value[:3])
                item.node_tree.links.new(radiance.outputs["Color"], shader.inputs["Emission Color"])
    return result


def station_finish(part, point, material):
    """Separate the ordinary terminal's visual skins from integer casing faces."""
    section = part["part"]
    if section not in {"SE_Ground_Structure", "SE_Orbital_Shell", "SE_Orbital_Roof"}:
        return point
    origin = part["origin"]
    x, height, z = (value + offset for value, offset in zip(point, origin))
    step = 1 / 16
    ground = section == "SE_Ground_Structure"
    edge_x, edge_z = ((-16, 17), (-16, 17)) if ground else ((-12, 13), (-8, 9))
    walls_x = {edge_x[0]: -step, edge_x[0] + 1: -step, edge_x[1] - 1: step, edge_x[1]: step}
    walls_z = {edge_z[0]: -step, edge_z[0] + 1: -step, edge_z[1] - 1: step, edge_z[1]: step}
    plate_top = -2 * step if ground and material == "sm_deck_steel" else -step
    elevations = {0: step, 1: plate_top}
    if ground:
        elevations[9] = -step
    elif section == "SE_Orbital_Roof":
        elevations.update({6: step, 7: -step})
    return (point[0] + walls_x.get(x, 0), point[1] + elevations.get(height, 0), point[2] + walls_z.get(z, 0))


def merge(files, name, directory, palette, collection, parts=None, open_windows=False):
    vertices, faces, normals, uvs, face_materials = [], [], [], [], []
    vertex_indices = {}
    face_indices = set()
    slots = {}
    for filename in files:
        positions, texcoords, directions = [], [], []
        with (directory / filename).open() as source:
            for line in source:
                tag, _, value = line.partition(" ")
                if tag == "v":
                    positions.append(tuple(map(float, value.split())))
                elif tag == "vt":
                    texcoords.append(tuple(map(float, value.split())))
                elif tag == "vn":
                    directions.append(blender_xyz(tuple(map(float, value.split()))))
                elif tag == "usemtl":
                    material = value.strip()
                    slot = slots.setdefault(material, len(slots))
                elif tag == "f":
                    if open_windows and ("glazing" in material or "observation_laminate" in material):
                        continue
                    corners = []
                    triangle_uvs, triangle_normals = [], []
                    # Game-space OBJ faces need a single reflected order for Blender winding.
                    for corner in reversed(value.split()):
                        v, t, n = (int(index) - 1 for index in corner.split("/"))
                        point = positions[v]
                        if parts is not None:
                            point = station_finish(parts[filename], point, material)
                        position = blender_xyz(point)
                        index = vertex_indices.setdefault(position, len(vertices))
                        if index == len(vertices):
                            vertices.append(position)
                        corners.append(index)
                        triangle_uvs.append(texcoords[t])
                        triangle_normals.append(directions[n])
                    triangle = tuple(sorted(corners))
                    if len(set(triangle)) < 3:
                        continue
                    if triangle in face_indices:
                        # Separate opposing surfaces or overlays authored on the same three points.
                        vertices.extend(vertices[index] for index in corners)
                        corners = list(range(len(vertices) - 3, len(vertices)))
                    face_indices.add(triangle)
                    uvs.extend(triangle_uvs)
                    normals.extend(triangle_normals)
                    faces.append(corners)
                    face_materials.append(slot)
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices, [], faces)
    if mesh.validate():
        raise ValueError(f"Invalid merged triangles in {name}")
    for material in slots:
        mesh.materials.append(palette[material])
    mesh.polygons.foreach_set("material_index", face_materials)
    mesh.polygons.foreach_set("use_smooth", [True] * len(faces))
    mesh.uv_layers.new().data.foreach_set("uv", [axis for uv in uvs for axis in uv])
    mesh.normals_split_custom_set(normals)
    obj = bpy.data.objects.new(name, mesh)
    collection.objects.link(obj)
    return obj


def export(obj, destination):
    obj.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(destination), export_format="GLB", use_selection=True,
                              export_animations=False, export_yup=True, export_texcoords=True)
    obj.select_set(False)


def collection(name, parent):
    group = bpy.data.collections.new(name)
    parent.children.link(group)
    return group


def station(family, scene, destination, orbit_x):
    source = ASSETS / (family + "_station")
    manifest = json.loads((source / "manifest.json").read_text())
    palette = materials(source)
    grouped = defaultdict(list)
    for part in manifest["sections"]:
        grouped[part["terminal"], tuple(part["origin"])].append(part)
    stations = {terminal: collection(terminal, scene.collection) for terminal in sorted({key[0] for key in grouped})}
    destination.mkdir(parents=True, exist_ok=True)
    sectors = []
    for index, ((terminal, origin), parts) in enumerate(sorted(grouped.items())):
        name = f"{terminal.lower()}_{index:03}"
        parts_by_file = {part["file"]: part for part in parts}
        obj = merge(parts_by_file, name, source, palette, stations[terminal], parts_by_file if family == "standard" else None)
        filename = name + ".glb"
        export(obj, destination / filename)
        bounds = [blender_xyz(point) for point in obj.bound_box]
        offset = Vector((0 if terminal.endswith("Ground") else orbit_x, 0, 0))
        obj.location = Vector(blender_xyz(origin)) + offset
        sectors.append({"file": filename, "terminal": terminal, "origin": origin,
                        "min": [origin[i] + min(point[i] for point in bounds) for i in range(3)],
                        "max": [origin[i] + max(point[i] for point in bounds) for i in range(3)],
                        "triangles": len(obj.data.polygons)})
    for marker in manifest["anchors"]:
        name = marker.get("id") or marker["name"]
        anchor = bpy.data.objects.new(name, None)
        anchor.empty_display_size = .5
        anchor.location = blender_xyz(marker["position"])
        if marker["terminal"].endswith("Orbit"):
            anchor.location.x += orbit_x
        stations[marker["terminal"]].objects.link(anchor)
    manifest["sections"] = sectors
    (destination / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(f"{family}: merged {sum(len(parts) for parts in grouped.values())} station parts into {len(sectors)} spatial sectors")
    return manifest["anchors"]


def modules(family, scene, destination):
    source = ASSETS / (family + "_modules")
    manifest = json.loads((source / "manifest.json").read_text())
    palette = materials(source)
    library = collection(f"{family} reusable modules", scene.collection)
    destination.mkdir(parents=True, exist_ok=True)
    meshes = {}
    for asset in manifest["assets"]:
        name = Path(asset["obj"]).stem
        obj = merge([asset["obj"]], name, source, palette, library)
        export(obj, destination / (name + ".glb"))
        meshes[name.removeprefix(family + "_")] = obj.data
        if "_pod_" in name:
            interior = merge([asset["obj"]], name + "_inside", source, palette, library, open_windows=True)
            export(interior, destination / (name + "_inside.glb"))
    library.hide_render = True
    library.hide_viewport = True
    return meshes


def preview(family, scene, meshes, markers, orbit_x):
    placements = collection("Example cabins and cable sections", scene.collection)
    upgrades = collection("Optional industrial modules", scene.collection)

    def place(asset, location, angle=0, group=placements):
        obj = bpy.data.objects.new(asset, meshes[asset])
        obj.location = blender_xyz(location)
        obj.rotation_euler.z = -angle
        group.objects.link(obj)
        return obj

    for marker in markers:
        name = marker.get("id") or marker["name"]
        orbit = marker["terminal"].endswith("Orbit")
        x, y, z = marker["position"]
        offset = orbit_x if orbit else 0
        if marker["role"] == "pod_bottom_datum" or "Cabin Dock" in name:
            angle = 0 if z > 0 else pi
            if family == "heavy" and abs(x) > abs(z):
                angle = pi / 2 if x > 0 else -pi / 2
            pod = "pod_passenger" if int(name.split()[-1]) % 2 else "pod_cargo"
            place(pod, (x + offset, y, z), angle)
        elif marker["role"] == "drive_well_bottom":
            angle = {(False, False): pi, (False, True): -pi / 2,
                     (True, False): pi / 2, (True, True): 0}[x > 0, z > 0]
            place("drive_iv", (x, y, z), angle)
        elif "Tether Joint" in name or marker["role"] == "tether_axis":
            offsets = (-46, -14) if orbit and family == "heavy" else (-64, -32) if orbit else (
                range(-162, 63, 32) if family == "heavy" else (-96, -64, -32, 0))
            for delta in offsets:
                section = place("cable_32m", (x + offset, y + delta, z))
                if orbit and family == "heavy" and delta == -14:
                    section.scale.z = 14 / 32
    if family == "heavy":
        with bpy.data.libraries.load(str(Path(__file__).with_name("heavy_space_elevator.blend")), link=False) as (_, target):
            target.collections = ["HE_Ground_GT_Structure"]
        structure = target.collections[0]
        scene.collection.children.link(structure)
        for obj in structure.objects:
            transform = obj.matrix_basis.copy()
            obj.parent = None
            obj.matrix_world = transform
        place("module_assembly", (orbit_x, 24, 96), group=upgrades)
        place("module_extraction", (orbit_x + 96, 24, 0), pi / 2, upgrades)
        place("module_mining", (orbit_x - 96, 24, 0), -pi / 2, upgrades)
    else:
        place("module_assembly", (orbit_x + 13, 0, .5), pi / 2, upgrades)
        place("module_extraction", (orbit_x - 12, 0, .5), -pi / 2, upgrades)
        place("module_mining", (orbit_x + .5, 0, 9), group=upgrades)
    upgrades.hide_viewport = True
    upgrades.hide_render = True


def cable_lods(destination):
    families = (
        ("standard", "transport_and_modules.blend", "SE_Cable_32m",
         ("Load ribbon", "Rail | web", "Lateral armored tension band", "Cross-spine load spreader"),
         ("Rack | braided traction", "Rail collar", "Armored flat electrical bus", "Cross-spine shear truss")),
        ("heavy", "heavy_transport_and_modules.blend", "SE_Heavy_Cable_32m",
         ("Main black tension ribbon", "Rail spine", "Primary cross collar", "Flat PWR primary bus"),
         ("Radiating truss upper chord", "Renewable rail wear face", "Rail clamp saddle", "Copper traction ribbon")),
    )
    for family, filename, collection_name, far_parts, medium_parts in families:
        bpy.ops.wm.open_mainfile(filepath=str(Path(__file__).with_name(filename)))
        scene = bpy.data.scenes.new(f"{family} LOD export")
        bpy.context.window.scene = scene
        source = bpy.data.collections[collection_name].all_objects
        for tier, parts in ((1, far_parts + medium_parts), (2, far_parts)):
            name = f"{family}_cable_32m_lod{tier}"
            points, faces, materials, face_slots = [], [], {}, []
            for obj in sorted(source, key=lambda item: item.name):
                if obj.type != "MESH" or not obj.name.startswith(parts) or not obj.data.materials:
                    continue
                center_height = obj.location.z
                if tier == 2 and obj.name.startswith(("Primary cross collar", "Cross-spine load spreader")) and center_height >= 16:
                    continue
                matrix = obj.matrix_world if obj.parent else obj.matrix_basis
                material = obj.data.materials[0]
                material.use_backface_culling = True
                slot = materials.setdefault(material, len(materials))
                offset = len(points)
                points.extend(matrix @ vertex.co for vertex in obj.data.vertices)
                for polygon in obj.data.polygons:
                    faces.append(tuple(offset + index for index in polygon.vertices))
                    face_slots.append(slot)
            model = bpy.data.meshes.new(name)
            model.from_pydata(points, [], faces)
            for material in materials:
                model.materials.append(material)
            model.polygons.foreach_set("material_index", face_slots)
            obj = bpy.data.objects.new(name, model)
            scene.collection.objects.link(obj)
            output = destination / (family + "_modules") / (name + ".glb")
            export(obj, output)
            import runpy
            runpy.run_path(str(Path(__file__).with_name("cable_materials.py")))["bake"](output)
            model.calc_loop_triangles()
            print(f"{name}: {len(model.loop_triangles)} triangles")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--blend", type=Path, default=Path(__file__).with_name("space_elevators_merged.blend"))
    parser.add_argument("--output", type=Path, default=ASSETS / "compiled")
    args = parser.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else [])
    bpy.ops.wm.read_factory_settings(use_empty=True)
    for family, orbit_x in (("standard", 84), ("heavy", 480)):
        scene = bpy.context.scene if family == "standard" else bpy.data.scenes.new("Heavy Elevator")
        if family == "standard":
            scene.name = "Standard Elevator"
        bpy.context.window.scene = scene
        scene.unit_settings.system = "METRIC"
        scene.unit_settings.length_unit = "METERS"
        markers = station(family, scene, args.output / (family + "_station"), orbit_x)
        meshes = modules(family, scene, args.output / (family + "_modules"))
        preview(family, scene, meshes, markers, orbit_x)
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                view = area.spaces.active
                view.clip_end = 4000
                view.overlay.show_extras = False
                view.shading.color_type = "MATERIAL"
                view.region_3d.view_perspective = "ORTHO"
                view.region_3d.view_location = (0, 0, 90)
                view.region_3d.view_distance = 480
                view.region_3d.view_rotation = Vector((.5, -.8, -.35)).to_track_quat("-Z", "Y")
    bpy.ops.wm.save_as_mainfile(filepath=str(args.blend.resolve()), compress=True)
    cable_lods(args.output.resolve())


if __name__ == "__main__":
    main()
