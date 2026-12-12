"""Export the recovery deck trim with Blender: blender -b --python this_file.py."""

from collections import defaultdict
from pathlib import Path
import sys

import bpy

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "tools"))
from blender_surface import finish_material, project_surface

ASSET = HERE.parents[1] / (
    "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/"
    "spacecraft/return_dock/deck.glb"
)


def material(name, color, metal=0.25, light=0, *, finish=None):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    mat.diffuse_color = (*color, 1)
    shader = next(node for node in mat.node_tree.nodes if node.type == "BSDF_PRINCIPLED")
    shader.inputs["Base Color"].default_value = (*color, 1)
    shader.inputs["Metallic"].default_value = metal
    shader.inputs["Roughness"].default_value = 0.48
    shader.inputs["Emission Color"].default_value = (*color, 1)
    shader.inputs["Emission Strength"].default_value = light
    if finish:
        finish_material(mat, shader, color, finish)
    return mat


# Rotate the layout into the import convention used by the GT dock presentation.
class Deck:
    def __init__(self):
        self.groups = defaultdict(lambda: ([], []))

    def box(self, mat, x0, z0, x1, z1, y0, y1):
        vertices, faces = self.groups[mat]
        offset = len(vertices)
        vertices.extend((-x, z, y) for y in (y0, y1) for x, z in (
            (x0, z0), (x1, z0), (x1, z1), (x0, z1)))
        faces.extend(tuple(offset + i for i in face) for face in (
            (0, 1, 2, 3), (7, 6, 5, 4), (4, 5, 1, 0),
            (5, 6, 2, 1), (6, 7, 3, 2), (7, 4, 0, 3)))

    def paint(self, mat, points, height=0.041):
        vertices, faces = self.groups[mat]
        offset = len(vertices)
        vertices.extend((-x, z, height) for x, z in points)
        faces.append(tuple(reversed(range(offset, offset + len(points)))))

    def finish(self):
        for mat, (vertices, faces) in self.groups.items():
            mesh = bpy.data.meshes.new(mat.name)
            mesh.from_pydata(vertices, [], faces)
            mesh.update()
            obj = bpy.data.objects.new(mat.name, mesh)
            bpy.context.scene.collection.objects.link(obj)
            mesh.materials.append(mat)
            project_surface(mesh, mat)


bpy.ops.wm.read_factory_settings(use_empty=True)
deck = Deck()
graphite = material("Embossed graphite", (0.043, 0.057, 0.075), finish="carbon")
alloy = material("Brushed steel heat tiles", (0.29, 0.37, 0.44), 0.66, finish="metal")
titanium = material("Fastener and grate", (0.14, 0.20, 0.25), 0.65, finish="metal")
charcoal = material("Thermal panel channels", (0.019, 0.024, 0.030), finish="carbon")
paint = material("Safety ochre", (0.95, 0.44, 0.052))
white = material("Landing stencil", (0.73, 0.86, 0.90))
guide = material("Blue runway indicators", (0.079, 0.71, 0.98), 0.04, 1.9)

# Each panel is inset from the next so the metal channels read even at a distance.
for x in range(-2, 3):
    for z in range(3, 8):
        deck.box(graphite, x - .495, z - .49, x + .495, z + .49, .008, .018)
        deck.box(alloy, x - .468, z - .466, x + .468, z + .466, .017, .030)
        for u in (-.43, .43):
            for v in (-.43, .43):
                deck.box(titanium, x + u - .019, z + v - .019, x + u + .019, z + v + .019, .029, .035)

# Flush lit rails and cable duct covers leave the receiving bus and GT hatches exposed.
for side in (-1, 1):
    center = side * 3.93
    for z in range(2, 9):
        deck.box(charcoal, center - .265, z - .46, center + .265, z + .46, .005, .055)
        deck.box(titanium, center - .231, z - .42, center + .231, z + .42, .054, .066)
        for bar in range(5):
            slot = z - .33 + bar * .15
            deck.box(charcoal, center - .190, slot, center + .190, slot + .035, .065, .073)
        if z > 2:
            light_x = side * 2.79
            deck.box(graphite, light_x - .103, z - .14, light_x + .103, z + .14, .010, .059)
            deck.box(guide, light_x - .065, z - .10, light_x + .065, z + .10, .058, .073)

for x in (-1, 1):
    for z in (2.72, 7.28):
        for i in range(4):
            u = x * .82 + i * .177 - .265
            deck.paint(paint, ((u, z - .14), (u + .10, z - .14), (u + .26, z + .14), (u + .16, z + .14)))

# White bars mark the central cargo touchdown point.
for x in (-1.18, 1.18):
    deck.box(white, x - .070, 4.13, x + .070, 5.87, .030, .039)
    deck.box(white, x - .30, 4.07, x + .30, 4.16, .030, .039)
    deck.box(white, x - .30, 5.84, x + .30, 5.93, .030, .039)
deck.box(white, -.24, 4.97, .24, 5.03, .030, .039)
deck.box(white, -.035, 4.75, .035, 5.25, .030, .039)

deck.finish()
ASSET.parent.mkdir(parents=True, exist_ok=True)
bpy.context.preferences.filepaths.save_version = 0
bpy.ops.wm.save_as_mainfile(filepath=str(HERE / "recovery_deck.blend"))
bpy.ops.export_scene.gltf(filepath=str(ASSET), export_format="GLB")
