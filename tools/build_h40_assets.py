"""Build the H-40 and LP-3 game meshes and editable Blender assembly."""

import importlib.util
import json
import sys
from pathlib import Path
from struct import pack
from zlib import compress

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_hv_render_json import ASSETS, bake
from build_hv_collision_assets import DATA, DEFINITIONS, MODELS, validate_obj
from surface_grain import _chunk, albedo_png

ROOT = Path(__file__).resolve().parents[1]
OUT = ASSETS / "heavy"
ART = ROOT / "art/spacecraft/heavy"
spec = importlib.util.spec_from_file_location("h40_geometry", ROOT / "tools/build_p01_assets.py")
geometry = importlib.util.module_from_spec(spec)
spec.loader.exec_module(geometry)
box, beam, square, tube = geometry.box, geometry.beam, geometry.square, geometry.tube

MATERIALS = {
    "ceramic": ((.82, .83, .79), "ceramic"),
    "alloy": ((.44, .49, .51), "metal"),
    "carbon": ((.12, .15, .17), "carbon"),
    "concrete": ((.28, .31, .33), "mineral"),
    "cargo": ((.24, .41, .49), "metal"),
    "yellow": ((.88, .67, .25), "ceramic"),
    "cloth": ((.87, .84, .72), "fabric"),
}
ORIGINS = {
    "h40_stage1": (0, 0, 0), "h40_stage2": (0, 0, 39.25),
    "h40_fairing_left": (-3, 0, 62), "h40_fairing_right": (3, 0, 62),
    "h40_capsule": (0, 0, 65), "h40_parachute": (0, 0, 75),
    "lp3_base": (0, 0, 0), "lp3_service": (16, 0, 1),
    "lp3_umbilical": (12, 0, 19), "lp3_clamp_left": (-6, 0, 6),
    "lp3_clamp_right": (6, 0, 6),
}


def rocket():
    part = "h40_stage1"
    square(part, "engine section", 2, 5.5, 3.9, 4.5, "carbon")
    square(part, "propellant tank", 5.5, 17, 4.5, 4.5)
    square(part, "tank support frame", 17, 17.4, 4.55, 4.55, "alloy")
    square(part, "oxidizer tank", 17.4, 36.55, 4.5, 4.5)
    square(part, "forward adapter", 36.55, 39.25, 4.5, 4.05, "carbon")
    for side in (-1, 1):
        box(part, f"interstage side shell {side}", (side * 3.97, 0, 41.55), (.18, 8.1, 4.6), "ceramic")
        box(part, f"interstage end shell {side}", (0, side * 3.97, 41.55), (7.73, .18, 4.6), "ceramic")
        for rail in (-1, 1):
            box(part, f"booster corner reinforcement {side} {rail}", (side * 4.51, rail * 4.19, 23),
                (.14, .26, 21), "alloy")
            box(part, f"service cover {side} {rail}", (rail * 2.98, side * 4.52, 11.8),
                (1.35, .1, 2.3), "cargo")
    for index, (x, y) in enumerate(((0, 0), (-2, -2), (-2, 2), (2, 2), (2, -2))):
        tube(part, f"engine bell {index}", [(0, .89), (.4, .89), (2.7, .38)], "carbon", 12,
             inner=[(0, .75), (.4, .71), (2.7, .23)])
        item = geometry.PARTS[part][-1]
        item["verts"] = [(px + x, py + y, z) for px, py, z in item["verts"]]
    for index in (-1, 1):
        box(part, f"external raceway {index}", (index * 4.43, 0, 22), (.36, .46, 32), "carbon")
        for height in (12, 25, 34):
            box(part, f"raceway brace {index} {height}", (index * 4.57, 0, height), (.23, .63, .48), "alloy")
    for index in range(4):
        height = 19.2 + index * .72
        box(part, f"booster tracking strip {index}", (0, -4.49, height), (1.13, .13, .23), "cargo")

    part = "h40_stage2"
    tube(part, "vacuum motor", [(39.25, 2), (40.25, 1.7), (43.5, .72)], "carbon", 24,
         inner=[(39.25, 1.8), (40.25, 1.55), (43.5, .5)])
    square(part, "vacuum motor mount", 42.5, 44.05, 3.1, 3.75, "carbon")
    square(part, "upper stage tank", 44.05, 53, 3.75, 3.75)
    square(part, "upper stage frame", 53, 53.4, 3.8, 3.8, "alloy")
    square(part, "upper stage oxidizer tank", 53.4, 61, 3.75, 3.75, "ceramic")
    square(part, "upper cargo adapter", 61, 62, 3.75, 3.52, "cargo")

    for suffix, direction in (("left", -1), ("right", 1)):
        part = "h40_fairing_" + suffix
        fairing = [(62, 3.8), (64, 4.85), (72.8, 4.85), (77.4, 2.22), (78, .86)]
        # Each fairing half keeps its own four planar surfaces and part-local release origin.
        verts = []
        for height, radius in fairing:
            chamfer = min(.21, radius * .12)
            profile = [(0, -radius), (radius - chamfer, -radius),
                       (radius, -radius + chamfer), (radius, radius - chamfer),
                       (radius - chamfer, radius), (0, radius)]
            verts.extend((direction * x, y, height) for x, y in profile)
        columns = 6
        faces = []
        for row in range(len(fairing) - 1):
            start = row * columns
            faces.extend((start + i, start + i + 1, start + i + columns + 1, start + i + columns)
                         for i in range(columns - 1))
            faces.append((start, start + columns, start + 2 * columns - 1, start + columns - 1))
        end = (len(fairing) - 1) * columns
        faces += [tuple(reversed(range(columns))), tuple(range(end, end + columns))]
        if direction == -1:
            faces = [tuple(reversed(face)) for face in faces]
        geometry.mesh(part, "separation shell " + suffix, verts, faces, "ceramic")

    part = "h40_capsule"
    square(part, "heat shield skirt", 65, 65.25, 2.9, 3.77, "carbon")
    square(part, "heat shield", 65.25, 65.65, 3.77, 3.77, "carbon")
    square(part, "recovery bus", 65.65, 69.52, 3.54, 3.54, "cargo")
    square(part, "capsule shoulders", 69.52, 71.9, 3.54, 2.1, "cargo")
    square(part, "nose cover", 71.9, 72.2, 2.1, 1.6, "alloy")
    for y in (-1.1, 1.1):
        box(part, f"cargo collar rail {y}", (4.04, y, 66), (1.42, .25, 2.46), "alloy")
    for height in (64.9, 67.1):
        box(part, f"cargo collar plate {height}", (4.04, 0, height), (1.42, 2, .24), "yellow")
    box(part, "recessed freight door", (4.04, 0, 66), (.12, 1.77, 1.87), "carbon")
    for x in (-3.42, 3.42):
        for y in (-3.42, 3.42):
            box(part, f"orientation thrusters {x} {y}", (x, y, 67.8), (.68, .68, .44), "alloy")
    tube("h40_parachute", "recovery canopy", [(75, 6.3), (76.7, 5.8), (78.4, 3.8), (79.15, .55)], "cloth", 24)
    for x, y in ((-5, 0), (5, 0), (0, -5), (0, 5)):
        beam("h40_parachute", f"bridle {x} {y}", (x, y, 75.5), (0, 0, 72), .055, "alloy")


def pad():
    part = "lp3_base"
    for x in (-13.25, 13.25):
        box(part, f"freestanding side wall {x}", (x, 0, 2.8), (10.2, 32, 3.4), "concrete")
        box(part, f"raised deck frame {x}", (x, 0, 4.67), (11.2, 32, .42), "carbon")
        for y in range(-14, 15, 4):
            box(part, f"deck slab {x} {y}", (x, y, 4.97), (11.09, 3.96, .17), "concrete")
            box(part, f"deck edge bearer {x} {y}", (x + (5.52 if x > 0 else -5.52), y, 4.28),
                (.34, 1.08, 1.12), "alloy")
        for y in (-12, 12):
            box(part, f"deck safety marker {x} {y}", (x, y, 5.067), (8.9, .12, .025), "yellow")
    for x in (-7.3, 7.3):
        box(part, f"exhaust trench {x}", (x, 0, 1.55), (.7, 33.8, .9), "alloy")
    for height in range(9):
        for x in (-14.5, 14.5):
            box(part, f"deck step {x} {height}", (x, 17.25 - height * .77, 1.12 + height * .43),
                (2.7, .79, .43), "concrete")
    part = "lp3_service"
    for x in (13, 18):
        for y in (2.6, 7.1):
            box(part, f"tower mast {x} {y}", (x, y, 13.2), (.37, .37, 17), "alloy")
    for height in (6, 11, 16, 21):
        box(part, f"service deck {height}", (15.5, 4.85, height), (5.5, 5.05, .25), "carbon")
        beam(part, f"tower cross brace {height}", (13, 2.6, height), (18, 2.6, height + 4), .21, "alloy")
        box(part, f"cargo winch {height}", (17.5, 5.2, height + .47), (1, 1.45, .7), "cargo")
    for y in (3.3, 4.05, 6.55):
        box(part, f"fuel and data conduit {y}", (18.45, y, 13.2), (.19, .19, 16.6), "yellow")
    for height in (7, 10, 13, 16, 19):
        box(part, f"conduit support {height}", (18.35, 4.85, height), (.57, 4.74, .12), "alloy")
    for name, x in (("left", -6), ("right", 6)):
        box("lp3_clamp_" + name, "hold-down shoe", (x, 0, 5.75), (2.9, 2.2, .72), "alloy")
        box("lp3_clamp_" + name, "drive unit", (x, 0, 6.33), (1.65, 1.7, .68), "yellow")
    box("lp3_umbilical", "feeding boom", (9.9, 2.6, 19), (10.2, .51, .73), "alloy")
    box("lp3_umbilical", "fuel transfer head", (4.64, 2.6, 19), (.59, .86, .91), "cargo")
    for y in (2.4, 2.8):
        box("lp3_umbilical", f"boom line {y}", (9.76, y, 19.49), (9.85, .11, .16), "yellow")


def export():
    OUT.mkdir(parents=True, exist_ok=True)
    rocket()
    pad()
    for name, (rgb, finish) in MATERIALS.items():
        albedo_png(OUT / (name + ".png"), rgb, finish)
    (OUT / "proto.mtl").write_text("".join(
        f"newmtl {name}\nKd 1 1 1\nmap_Kd {name}.png\n\n" for name in MATERIALS), encoding="ascii")
    parts = []
    for name, origin in ORIGINS.items():
        path = OUT / f"{name}.obj"
        geometry.export_obj(path, geometry.PARTS[name], origin, ground=name.startswith("lp3_"))
        lines = path.read_text(encoding="ascii").splitlines()
        _, count = validate_obj(lines)
        collision = "none" if name == "h40_parachute" else "surface"
        part = dict(id=name, obj=path.name, origin_minecraft=[origin[0], origin[2], -origin[1]],
                    triangles=count, collision=collision)
        if collision != "none":
            lines = [line for line in lines if not line.startswith(("mtllib ", "usemtl "))]
            (MODELS / path.name).write_text("\n".join(lines) + "\n", encoding="ascii")
            profile = dict(version=1, model=f"immersiveastra:assimp_collision_models/hv/{path.name}",
                           cubeSize=.5 if name.startswith("lp3_") else .25, mergeBoxes=True, maxBoxes=4096,
                           maxVoxels=4_000_000, fill=collision)
            (DEFINITIONS / f"hv_{name}.json").write_text(json.dumps(profile, indent=2) + "\n", encoding="ascii")
        parts.append(part)
        bake(OUT, part)
    manifest = dict(parts=parts, hardpoints={"h40": {"freight_collar": [4.75, 66, 0]},
                                           "lp3": {"launch_axis": [0, 6, 0]}})
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="ascii")
    print(f"H-40 and LP-3: {len(parts)} meshes, {sum(part['triangles'] for part in parts)} triangles")


def item_icons():
    assets = ASSETS.parent
    models = assets / "models/item"
    textures = assets / "textures/item"
    parts = {
        "h40_stage1": ("--aaaa--", "-bccccb-", "-bcdccb-", "-bcdccb-", "-bcdccb-", "-baaacb-", "--b-b---"),
        "h40_stage2": ("---ee---", "--acdb--", "--acdb--", "--abcd--", "--aaab--", "---bb---"),
        "h40_capsule": ("---aa---", "--acce--", "-adccdb-", "-adedeb-", "-addcdb-", "--bbbb--"),
        "h40_recovered_capsule": ("---bb---", "--bcce--", "-bdcddb-", "-bebddb-", "-bbdbdb-", "--bbbb--"),
        "h40_kit": ("---ca---", "--acdb--", "--accb--", "--acdb--", "--acdb--", "--abcd--", "--babb--", "---bb---"),
    }
    colors = {"-": (0, 0, 0, 0), "a": (116, 131, 139, 255), "b": (35, 47, 57, 255),
              "c": (209, 210, 195, 255), "d": (90, 140, 160, 255), "e": (227, 184, 76, 255)}
    for name, source in parts.items():
        rows = ["-" * 8] * (8 - len(source)) + list(source)
        raw = bytearray()
        for row in rows:
            pixels = b"".join(bytes(colors[pixel]) * 2 for pixel in row)
            raw.extend((b"\0" + pixels) * 2)
        header = pack(">2I5B", 16, 16, 8, 6, 0, 0, 0)
        (textures / f"{name}.png").write_bytes(
            b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", header) + _chunk(b"IDAT", compress(raw)) + _chunk(b"IEND", b""))
        (models / f"{name}.json").write_text(json.dumps(
            {"parent": "minecraft:item/generated", "textures": {"layer0": f"immersiveastra:item/{name}"}},
            indent=2) + "\n", encoding="ascii")


def blender_source():
    import bpy
    from mathutils import Vector

    ART.mkdir(parents=True, exist_ok=True)
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    scene = bpy.context.scene
    scene.name = "H40_LP3"
    materials = {}
    for name, (color, finish) in MATERIALS.items():
        mat = bpy.data.materials.new(name)
        mat.diffuse_color = (*color, 1)
        mat.use_nodes = True
        shader = mat.node_tree.nodes.get("Principled BSDF")
        shader.inputs["Metallic"].default_value = .6 if finish == "metal" else .05
        shader.inputs["Roughness"].default_value = .45 if finish == "metal" else .69
        tex = mat.node_tree.nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(str(OUT / (name + ".png")))
        tex.image.pack()
        mat.node_tree.links.new(tex.outputs["Color"], shader.inputs["Base Color"])
        materials[name] = mat
    for name, origin in ORIGINS.items():
        collection = bpy.data.collections.new(name)
        scene.collection.children.link(collection)
        pivot = bpy.data.objects.new(name, None)
        collection.objects.link(pivot)
        pivot.location = Vector(origin) + Vector((0, 0, 6 if name.startswith("h40_") else 0))
        for part in geometry.PARTS[name]:
            mesh = bpy.data.meshes.new(part["name"])
            mesh.from_pydata([Vector(p) - Vector(origin) for p in part["verts"]], [], part["faces"])
            mesh.materials.append(materials[part["material"]])
            uv = mesh.uv_layers.new()
            for polygon in mesh.polygons:
                coords = geometry.face_uv(part["verts"], part["faces"][polygon.index], part["material"], True)
                for loop, point in zip(polygon.loop_indices, coords):
                    uv.data[loop].uv = point
            item = bpy.data.objects.new(part["name"], mesh)
            collection.objects.link(item)
            item.parent = pivot
            if name == "h40_parachute":
                item.hide_set(True)
                item.hide_render = True
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART / "h40_lp3.blend"))


if __name__ == "__main__":
    export()
    item_icons()
    if "--blend" in sys.argv:
        blender_source()
