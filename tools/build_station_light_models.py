"""Author station fixtures in Blender and export their cuboids as Minecraft block models."""
import json
from pathlib import Path

import bpy

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra"
SOURCE = ROOT / "art/station-lighting.blend"

# Coordinates are in sixteenths of a metre. Blender Z is the light's outward normal.
FIXTURES = {
    "station_light_panel": [
        ("housing", (1, 1, 0), (15, 15, 2)),
        ("frame", (1, 1, 2), (2, 15, 3)), ("frame", (14, 1, 2), (15, 15, 3)),
        ("frame", (2, 1, 2), (14, 2, 3)), ("frame", (2, 14, 2), (14, 15, 3)),
        ("lens", (2, 2, 2), (14, 14, 3)),
    ],
    "station_light_strip": [
        ("housing", (0, 4, 0), (16, 12, 2)),
        ("frame", (0, 4, 2), (16, 5, 4)), ("frame", (0, 11, 2), (16, 12, 4)),
        ("lens", (1, 5, 2), (15, 11, 3)),
        ("trim", (0, 5, 2), (1, 11, 3)), ("trim", (15, 5, 2), (16, 11, 3)),
    ],
    "station_light_industrial": [
        ("housing", (3, 3, 0), (13, 13, 2)),
        ("frame", (3, 3, 2), (4, 13, 6)), ("frame", (12, 3, 2), (13, 13, 6)),
        ("trim", (4, 3, 2), (12, 4, 6)), ("trim", (4, 12, 2), (12, 13, 6)),
        ("lens", (4, 4, 2), (12, 12, 5)),
        ("frame", (4, 7.5, 5), (12, 8.5, 6)),
    ],
    "station_light_deck": [
        ("deck", (0, 0, 0), (16, 16, 15)),
        ("deck", (0, 0, 15), (4, 16, 16)), ("deck", (12, 0, 15), (16, 16, 16)),
        ("deck", (4, 0, 15), (12, 4, 16)), ("deck", (4, 12, 15), (12, 16, 16)),
        ("lens", (4, 4, 15), (12, 12, 16)),
    ],
}
PALETTE = {
    "housing": (43, 59, 75), "frame": (90, 124, 132), "trim": (168, 116, 68),
    "lens": (183, 234, 229), "deck": (57, 73, 87),
}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def author_meshes():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    materials = {}
    for name, color in PALETTE.items():
        material = bpy.data.materials.new(name)
        normalized = tuple(c / 255 for c in color)
        material.diffuse_color = (*normalized, 1)
        material.use_nodes = True
        shader = next(n for n in material.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
        shader.inputs["Base Color"].default_value = (*normalized, 1)
        shader.inputs["Metallic"].default_value = 0.55 if name != "lens" else 0.0
        if name == "lens":
            shader.inputs["Emission Color"].default_value = (*normalized, 1)
            shader.inputs["Emission Strength"].default_value = 2.0
        materials[name] = material

    result = {}
    for index, (name, parts) in enumerate(FIXTURES.items()):
        collection = bpy.data.collections.new(name)
        bpy.context.scene.collection.children.link(collection)
        # Offset the four collections for inspection while retaining a local export origin.
        origin = index * 1.25
        result[name] = []
        for material, start, stop in parts:
            center = tuple((lo + hi) / 32 for lo, hi in zip(start, stop))
            bpy.ops.mesh.primitive_cube_add(size=1, location=(center[0] + origin, center[1], center[2]))
            obj = bpy.context.object
            obj.name = f"{name}/{material}"
            obj.dimensions = tuple((hi - lo) / 16 for lo, hi in zip(start, stop))
            bpy.context.view_layer.update()
            obj.data.materials.append(materials[material])
            for old in tuple(obj.users_collection):
                old.objects.unlink(obj)
            collection.objects.link(obj)
            result[name].append((obj, origin, material))
    SOURCE.parent.mkdir(parents=True, exist_ok=True)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.context.scene.tool_settings.use_snap = True
    bpy.context.scene.unit_settings.system = "METRIC"
    bpy.ops.wm.save_as_mainfile(filepath=str(SOURCE))
    return result


def elements(objects, cross=False, lit=False):
    result = []
    for obj, origin, material in objects:
        points = [obj.matrix_world @ vertex.co for vertex in obj.data.vertices]
        # X and Y are Blender's mounting plane; Minecraft uses X and Z.
        xyz = [((p.y if cross else p.x - origin) * 16, p.z * 16,
                (p.x - origin if cross else p.y) * 16) for p in points]
        faces = {}
        for direction in ("down", "up", "north", "south", "west", "east"):
            face = {"texture": "#" + material}
            if material == "lens" and direction == "up":
                face["tintindex"] = 0
                if lit:
                    face["forge_data"] = {"block_light": 15, "ambient_occlusion": False}
            faces[direction] = face
        result.append({
            "from": [round(min(c), 5) for c in zip(*xyz)],
            "to": [round(max(c), 5) for c in zip(*xyz)],
            **({"shade": False} if material == "lens" and lit else {}),
            "faces": faces,
        })
    return result


def variants(models):
    for kind, objects in models.items():
        for cross in ([False, True] if kind.endswith("_strip") else [False]):
            base = kind + ("_cross" if cross else "")
            for lit in (False, True):
                name = base + ("_lit" if lit else "")
                textures = {n: "immersiveastra:block/lighting/" + n for n in ("housing", "frame", "trim")}
                textures.update({"particle": textures["housing"], "deck": "immersiveastra:block/s0_floor",
                                 "lens": "immersiveastra:block/lighting/" + ("lens_on" if lit else "lens_off")})
                write_json(ASSETS / "models/block/lighting" / f"{name}.json",
                           {"parent": "minecraft:block/block", "textures": textures,
                            "elements": elements(objects, cross, lit)})

    directions = {"up": (0, 0), "down": (180, 0), "north": (90, 0), "east": (90, 90),
                  "south": (90, 180), "west": (90, 270)}
    ids = ["station_light_panel", "station_light_industrial", "station_light_deck"]
    ids += [f"station_light_strip_{n}" for n in (2, 3, 4)]
    display = {
        "gui": {"rotation": [25, 135, 0], "translation": [0, 2, 0], "scale": [0.81, 0.81, 0.81]},
        "ground": {"translation": [0, 3, 0], "scale": [0.42, 0.42, 0.42]},
        "thirdperson_righthand": {"rotation": [70, -38, 0], "translation": [0, 4, -1], "scale": [0.55, 0.55, 0.55]},
        "firstperson_righthand": {"rotation": [15, -35, 0], "scale": [0.74, 0.74, 0.74]},
        "fixed": {"rotation": [90, 0, 0], "scale": [0.8, 0.8, 0.8]},
    }
    for lamp in ids:
        strip = lamp.startswith("station_light_strip_")
        shape = "station_light_strip" if strip else lamp
        rules = []
        for face, (pitch, yaw) in directions.items():
            for rotated in ([False, True] if strip else [False]):
                cross = rotated and face not in ("up", "down")
                rotation_y = (yaw + (90 if rotated and not cross else 0)) % 360
                for lit in (False, True):
                    when = {"facing": face, "level": ("1|2|3|4" if lit else "0")}
                    if strip:
                        when["rotated"] = str(rotated).lower()
                    model = shape + ("_cross" if cross else "") + ("_lit" if lit else "")
                    apply = {"model": "immersiveastra:block/lighting/" + model}
                    if pitch:
                        apply["x"] = pitch
                    if rotation_y:
                        apply["y"] = rotation_y
                    rules.append({"when": when, "apply": apply})
        write_json(ASSETS / "blockstates" / f"{lamp}.json", {"multipart": rules})
        write_json(ASSETS / "models/item" / f"{lamp}.json", {
            "parent": "immersiveastra:block/lighting/" + shape + "_lit", "display": display,
        })


def bitmap(destination, width, height, pixels):
    image = bpy.data.images.new(destination.stem, width=width, height=height, alpha=True)
    flat = []
    for row in reversed(pixels):
        for pixel in row:
            flat.extend(value / 255 for value in pixel)
    image.pixels.foreach_set(flat)
    destination.parent.mkdir(parents=True, exist_ok=True)
    image.filepath_raw = str(destination)
    image.file_format = "PNG"
    image.save()
    bpy.data.images.remove(image)


def textures():
    target = ASSETS / "textures/block/lighting"
    for name, (r, g, b) in {**{k: PALETTE[k] for k in ("housing", "frame", "trim")},
                           "lens_on": (236, 243, 246), "lens_off": (73, 98, 108)}.items():
        pixels = []
        for y in range(16):
            row = []
            for x in range(16):
                shade = (4 if (x + 2 * y) % 7 == 0 else 0) + (8 if y % 8 == 1 else -5 if y % 8 == 7 else 0)
                row.append(tuple(max(0, min(channel + shade, 255)) for channel in (r, g, b)) + (255,))
            pixels.append(row)
        bitmap(target / f"{name}.png", 16, 16, pixels)
    bitmap(target / "lens_on_s.png", 16, 16, [[(126, 14, 0, 232)] * 16 for _ in range(16)])

    art = [
        "................", "................", ".....kkkkkk.....", "....kbbbbbbk....",
        "....kbccccbk....", "....kbccccbk....", "....kbwwcabk....", "....kbccccbk....",
        "....kbbbbbbk....", "....kbdgdbbk....", "....kbdgdbbk....", "....kbdddbbk....",
        "....kbbbbbbk....", ".....kkkkkk.....", "................", "................",
    ]
    palette = {".": (0, 0, 0, 0), "k": (21, 29, 41, 255), "b": (57, 83, 97, 255), "c": (84, 185, 188, 255),
               "a": (220, 171, 96, 255), "w": (194, 245, 237, 255), "d": (39, 52, 65, 255), "g": (111, 144, 152, 255)}
    bitmap(ASSETS / "textures/item/lighting_dimmer.png", 16, 16, [[palette[c] for c in row] for row in art])
    write_json(ASSETS / "models/item/lighting_dimmer.json", {
        "parent": "minecraft:item/generated", "textures": {"layer0": "immersiveastra:item/lighting_dimmer"},
    })


if __name__ == "__main__":
    variants(author_meshes())
    textures()
