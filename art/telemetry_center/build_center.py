"""Rebuild the telemetry center in Blender 5.2, including the shared game layout."""

import json
import sys
from collections import defaultdict
from pathlib import Path

import bpy
from mathutils import Matrix, Vector

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from blender_surface import finish_material, project_surface

ART = Path(__file__).resolve().parent
RESOURCES = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources"
ASSETS = RESOURCES / "assets/immersiveastra/spacecraft/telemetry_center"
WIDTH, DEPTH, HEIGHT = 33, 25, 9
MIN_X = -(WIDTH // 2)


def cell(x, y, z):
    if z == 0 and y == 1:
        if x == -5:
            return "S"
        if x == 5:
            return "E"
    side = abs(x) == 16
    end = z in (0, 24)
    edge = side or end
    if y == 8:
        return "C" if edge or (abs(x) <= 4 and 20 <= z <= 23) else " "
    if y == 0:
        return "C"
    if y == 7:
        return "L" if abs(x) in (5, 10) and z in (5, 11, 17, 21) else "C"
    if edge:
        if y <= 3 and ((z == 0 and abs(x) <= 2) or (side and 19 <= z <= 21)):
            return "A"
        pier = (side and z % 6 == 0) or abs(x) in (3, 9, 16)
        if 2 <= y <= 4 and not pier and (side or (z == 0 and abs(x) >= 6)):
            return "G"
        return "C"
    if z == 23 and 0 <= x <= 14 and 2 <= y <= 5:
        return "M"
    if y == 1 and z in (8, 12, 16, 19) and x in (3, 4, 5, 8, 9, 10, 12, 13, 14):
        return "D"
    if 1 <= y <= 3 and z in (6, 10, 14, 18, 21) and x in (-14, -13, -10, -9, -6, -5):
        return "R"
    return " "


def write_layout():
    rows = [
        ["".join(cell(x, y, z) for x in range(MIN_X, MIN_X + WIDTH)) for y in range(HEIGHT)]
        for z in range(DEPTH)
    ]
    path = RESOURCES / "data/immersiveastra/telemetry/center_layout.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(rows, indent=2) + "\n", encoding="utf-8")


def material(name, rgb, metallic=0.0, roughness=0.52, alpha=1.0, emission=0.0, *, finish=None):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    mat.diffuse_color = (*rgb, alpha)
    shader = next(node for node in mat.node_tree.nodes if node.type == "BSDF_PRINCIPLED")
    shader.inputs["Base Color"].default_value = (*rgb, alpha)
    shader.inputs["Metallic"].default_value = metallic
    shader.inputs["Roughness"].default_value = roughness
    shader.inputs["Alpha"].default_value = alpha
    shader.inputs["Emission Color"].default_value = (*rgb, 1)
    shader.inputs["Emission Strength"].default_value = emission
    if finish:
        finish_material(mat, shader, rgb, finish)
    return mat


class Geometry:
    def __init__(self, name):
        self.collection = bpy.data.collections.new(name)
        bpy.context.scene.collection.children.link(self.collection)
        self.groups = defaultdict(lambda: ([], []))

    def box(self, mat, x0, y0, z0, x1, y1, z1):
        vertices, faces = self.groups[mat]
        begin = len(vertices)
        vertices.extend(
            (x, -z, y) for y, z, x in (
                (y0, z0, x0), (y0, z0, x1), (y0, z1, x1), (y0, z1, x0),
                (y1, z0, x0), (y1, z0, x1), (y1, z1, x1), (y1, z1, x0),
            )
        )
        faces.extend(tuple(begin + i for i in face) for face in (
            (0, 1, 2, 3), (7, 6, 5, 4), (4, 5, 1, 0),
            (5, 6, 2, 1), (6, 7, 3, 2), (7, 4, 0, 3),
        ))

    def finish(self):
        for mat, (verts, faces) in self.groups.items():
            name = f"{self.collection.name} · {mat.name}"
            mesh = bpy.data.meshes.new(name)
            mesh.from_pydata(verts, [], faces)
            mesh.update()
            obj = bpy.data.objects.new(name, mesh)
            self.collection.objects.link(obj)
            obj.data.materials.append(mat)
            project_surface(mesh, mat)
        return list(self.collection.objects)


def structural_volumes(symbol):
    pending = {(x, y, z) for x in range(-16, 17) for y in range(9) for z in range(25) if cell(x, y, z) == symbol and not (z == 0 and y == 1 and x in (-4, 6, 7))}
    while pending:
        x, y, z = min(pending, key=lambda block: (block[1], block[2], block[0]))
        xmax, zmax = x, z
        while (xmax + 1, y, z) in pending:
            xmax += 1
        while all((column, y, zmax + 1) in pending for column in range(x, xmax + 1)):
            zmax += 1
        for column in range(x, xmax + 1):
            for depth in range(z, zmax + 1):
                pending.remove((column, y, depth))
        yield x - .5, y, z - .5, xmax + .5, y + 1, zmax + .5


def build():
    shell = Geometry("Exterior")
    hall = Geometry("Control Hall")
    clad = material("Ceramic alloy · arctic gray", (.49, .56, .61), .30, finish="ceramic")
    graphite = material("Structural graphite", (.044, .059, .071), .30, finish="carbon")
    beam = material("Bead-blasted nickel", (.19, .25, .29), .51, finish="metal")
    orange = material("Safety orange", (.85, .235, .028), .16)
    glass = material("Blue observation glass", (.10, .36, .48), .1, .20, .32)
    blue = material("Instrument glass", (.009, .041, .076), .2, .30)
    signal = material("Cyan displays", (.032, .45, .56), .05, emission=.80)
    white = material("Ceiling LEDs", (.70, .84, .95), emission=1.8)
    mat_floor = material("Anti-slip aisle", (.073, .106, .12), .07, .71, finish="mineral")
    for bounds in structural_volumes("C"):
        y = bounds[1]
        shell.box(graphite if y in (0, 8) else clad, *bounds)
    for x in (-16, 16):
        for z in range(0, 25, 6):
            # Within the solid pier envelope. Leave all doors and windows clear.
            if z in (18, 24) or z <= 12:
                shell.box(beam, x - .51, .1, z - .49, x + .51, 7.65, z + .49)
                shell.box(orange, x - .525, 5.83, z - .43, x + .525, 6.03, z + .43)
        shell.box(graphite, x - .51, 6.12, -.5, x + .51, 6.37, 24.5)
    for x in (-15, -9, -3, 3, 9, 15):
        shell.box(beam, x - .26, .2, -.54, x + .26, 6.85, -.49)
    shell.box(orange, -3.6, 4.28, -.548, 3.6, 4.52, -.49)
    shell.box(graphite, -11.8, 5.26, -.55, 11.8, 5.48, -.49)
    for x in (-10, 10):
        shell.box(orange, x - 1.6, 5.20, -.56, x + 1.6, 5.56, -.49)
    for x in range(-16, 17):
        for z in range(25):
            for y in (2, 3, 4):
                if cell(x, y, z) != "G":
                    continue
                if abs(x) == 16:
                    shell.box(glass, x - .075, y, z - .5, x + .075, y + 1, z + .5)
                    shell.box(beam, x - .21, y, z - .5, x + .21, y + .075, z + .5)
                else:
                    shell.box(glass, x - .5, y, z - .075, x + .5, y + 1, z + .075)
                    shell.box(beam, x - .5, y, z - .21, x + .5, y + .075, z + .21)
    for x in (-2.4, 2.4):
        hall.box(orange, x - .036, 1.001, .75, x + .036, 1.006, 22.4)
    hall.box(mat_floor, -2.25, 1.001, .55, 2.25, 1.004, 22.4)
    for z in (3.6, 8.1, 12.1, 16.1, 21.1):
        for x in (-2.83, 2.83):
            hall.box(orange, x - .28, 1.001, z, x + .28, 1.007, z + .09)
    for bounds in structural_volumes("L"):
        x, y, z, a, b, c = bounds
        hall.box(beam, x, y, z, a, b, c)
        hall.box(white, x + .09, y - .045, z + .09, a - .09, y+.012, c - .09)
    for z in (8, 12, 16, 19):
        for x in (4, 9, 13):
            hall.box(graphite, x-1.5, 1, z-.5, x+1.5, 1.30, z+.5)
            hall.box(beam, x-1.5, 1.30, z-.5, x+1.5, 1.64, z+.5)
            hall.box(clad, x-1.5, 1.64, z-.5, x+1.5, 1.72, z+.5)
            hall.box(orange, x-1.38, 1.45, z-.507, x-1.22, 1.59, z-.497)
            for offset in (-.94, 0, .94):
                hall.box(graphite, x+offset-.40, 1.72, z+.005, x+offset+.40, 1.98, z+.465)
                hall.box(blue, x+offset-.37, 1.76, z-.006, x+offset+.37, 1.94, z+.005)
                hall.box(signal, x+offset-.30, 1.80, z-.008, x+offset+.17, 1.83, z-.006)
    rack = Geometry("Compute cabinet")
    x, z = 0, 0
    rack.box(graphite, x-1, 1, z-.5, x+1, 4, z+.5)
    for offset in (-.91, .91):
        rack.box(beam, x+offset-.035, 1, z-.505, x+offset+.035, 4, z-.49)
    for tray in range(11):
        y = 1.16 + tray * .244
        rack.box(beam, x-.86, y, z-.514, x+.86, y+.17, z-.49)
        rack.box(blue, x-.65, y+.03, z-.52, x+.50, y+.13, z-.511)
        rack.box(signal, x+.61, y+.053, z-.522, x+.68, y+.097, z-.513)
        led = orange if (tray + z) % 5 == 0 else signal
        rack.box(led, x+.73, y+.053, z-.522, x+.80, y+.097, z-.513)
    for z in (3, 9, 15):
        shell.box(graphite, 16.45, 4.7, z-1.25, 17.3, 6.2, z+1.25)
        for vent in range(10):
            y = 4.82 + vent * .126
            shell.box(clad, 17.30, y, z-1.10, 17.37, y+.054, z+1.10)
        shell.box(orange, 17.37, 5.95, z+.76, 17.39, 6.04, z+.98)
    for x in (-14.4, -13.9, -13.4):
        hall.box(beam, x, 5.8, 1.5, x+.09, 5.9, 22.3)
    for z in range(2, 23, 2):
        hall.box(graphite, -14.55, 5.73, z, -13.1, 5.81, z+.1)
    for z in range(2, 23):
        for x in range(-15, -2):
            hall.box(mat_floor, x-.47, 1.001, z-.47, x+.47, 1.013, z+.47)
    hall.box(graphite, -.5, 2, 22.5, 14.5, 6, 23.5)
    for i in range(4):
        x0, x1 = -.31+i*3.75, 3.07+i*3.75
        hall.box(beam, x0-.055, 2.27, 22.45, x1+.055, 5.71, 22.51)
        hall.box(blue, x0, 2.34, 22.43, x1, 5.64, 22.46)
        hall.box(signal, x0+.13, 5.42, 22.419, x1-.13, 5.46, 22.431)
    roof = Geometry("Expansion plant")
    for z in (4, 12, 20):
        roof.box(beam, -1.65, 8, z-1.9, 1.65, 8.14, z+1.9)
        roof.box(clad, -1.45, 8.14, z-1.70, 1.45, 8.81, z+1.70)
        for x in (-.72, .72):
            roof.box(graphite, x-.56, 8.81, z-1.4, x+.56, 8.86, z+1.4)
            for n in range(12):
                a = z-1.3+n*.23
                roof.box(beam, x-.52, 8.86, a, x+.52, 8.92, a+.07)
        roof.box(orange, -1.46, 8.24, z-1.4, -1.45, 8.37, z+.5)
    for x in (-.25, .25):
        roof.box(beam, x-.08, 8.02, .5, x+.08, 8.18, 23.5)
    return shell.finish(), hall.finish(), rack.finish(), roof.finish()


def export(name, objects):
    bpy.ops.object.select_all(action="DESELECT")
    originals = []
    try:
        for obj in objects:
            original = obj.data
            mesh = original.copy()
            # AssimpLoader negates the exported glTF Z. Pre-flip Blender Y so its
            # runtime meshes line up with the positive depth in the shared blueprint.
            mesh.transform(Matrix.Diagonal((1, -1, 1, 1)))
            mesh.flip_normals()
            originals.append((obj, original, mesh))
            obj.data = mesh
            obj.select_set(True)
        bpy.ops.export_scene.gltf(filepath=str(ASSETS / (name + ".glb")), export_format="GLB",
                                  use_selection=True, export_yup=True)
    finally:
        for obj, original, mesh in originals:
            obj.data = original
            bpy.data.meshes.remove(mesh)


def camera(look_from, target):
    bpy.ops.object.camera_add(location=look_from)
    obj = bpy.context.object
    obj.rotation_euler = (Vector(target) - obj.location).to_track_quat("-Z", "Y").to_euler()
    bpy.context.scene.camera = obj
    return obj


def preview(path):
    path.mkdir(parents=True, exist_ok=True)
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_WORKBENCH"
    scene.render.resolution_x, scene.render.resolution_y = 1200, 760
    scene.render.resolution_percentage = 100
    scene.display.shading.color_type = "MATERIAL"
    scene.display.shading.light = "STUDIO"
    scene.display.shading.show_shadows = True
    scene.display.shading.show_cavity = True
    scene.display.shading.cavity_type = "BOTH"
    camera((41, 34, 27), (0, -11.5, 3.5)).data.lens = 40
    scene.render.filepath = str(path / "telemetry-exterior.png")
    bpy.ops.render.render(write_still=True)
    camera((.35, -2.4, 3.55), (1.3, -18.6, 3.05)).data.lens = 19
    scene.display.shading.show_shadows = False
    scene.render.filepath = str(path / "telemetry-interior.png")
    bpy.ops.render.render(write_still=True)
    camera((12, -5.2, 3.5), (8, -22.7, 3.35)).data.lens = 24
    scene.render.filepath = str(path / "telemetry-operations.png")
    bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    bpy.ops.wm.read_factory_settings(use_empty=True)
    ASSETS.mkdir(parents=True, exist_ok=True)
    write_layout()
    shell, hall, rack, roof = build()
    export("exterior", shell)
    export("interior", hall)
    export("rack", rack)
    export("plant", roof)
    for obj in roof:
        obj.hide_render = True
        obj.hide_set(True)
    for obj in rack:
        obj.location = (-13.5, -6, 0)
        twin = obj.copy()
        twin.location.y = -10
        obj.users_collection[0].objects.link(twin)
    camera((41, 34, 27), (0, -11.5, 3.5)).data.lens = 40
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART / "telemetry_center.blend"))
    if "--" in sys.argv and sys.argv.index("--") + 1 < len(sys.argv):
        preview(Path(sys.argv[sys.argv.index("--") + 1]))
