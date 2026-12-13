"""Build the four IA metallurgy concepts and render an orthographic 2 × 2 preview."""

from math import pi
from pathlib import Path

import bpy
from mathutils import Vector


OUT = Path(__file__).resolve().parent
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
scene = bpy.context.scene


def mat(name, color, metal=0.0, rough=0.38, glow=0.0, alpha=1.0):
    material = bpy.data.materials.new(name)
    material.diffuse_color = (*color, alpha)
    material.use_nodes = True
    node = material.node_tree.nodes.get("Principled BSDF")
    node.inputs["Base Color"].default_value = (*color, 1)
    node.inputs["Metallic"].default_value = metal
    node.inputs["Roughness"].default_value = rough
    node.inputs["Emission Color"].default_value = (*color, 1)
    node.inputs["Emission Strength"].default_value = glow
    node.inputs["Alpha"].default_value = alpha
    return material


iron = mat("Graphite powder-coat", (0.048, 0.068, 0.088), 0.63)
frame = mat("Manganese enamel", (0.12, 0.18, 0.22), 0.52)
ceramic = mat("Warm grey ceramic armor", (0.49, 0.53, 0.52), 0.23)
steel = mat("Brushed tool steel", (0.29, 0.38, 0.43), 0.75)
soot = mat("Gasket rubber", (0.016, 0.021, 0.026), 0.13, 0.65)
warning = mat("Ochre safety enamel", (0.81, 0.38, 0.042), 0.24)
teal = mat("Pine blue enamel", (0.022, 0.27, 0.31), 0.48)
amber = mat("Burnt orange enamel", (0.55, 0.13, 0.042), 0.41)
copper = mat("Drawn copper", (0.60, 0.22, 0.087), 0.72)
indigo = mat("Violet-blue enamel", (0.18, 0.15, 0.41), 0.37)
green = mat("Inspection green enamel", (0.14, 0.31, 0.17), 0.38)
cyan_light = mat("Cool status LED", (0.08, 0.76, 0.94), 0.20, 0.22, 1.4)
hot_light = mat("Hot process LED", (1.0, 0.21, 0.035), 0.14, 0.23, 1.2)
lime_light = mat("Test complete LED", (0.55, 0.91, 0.13), 0.11, 0.25, 1.2)
legend = mat("Ivory identification", (0.84, 0.87, 0.84), 0.08, 0.4, 0.13)
preview_title = mat("Preview title", (0.77, 0.86, 0.93), 0.0, 0.45, 1.1)
glass = mat("Smoked pressure glass", (0.14, 0.35, 0.45), 0.21, 0.13, alpha=0.24)
floor = mat("Display surface", (0.028, 0.045, 0.062), 0.20, 0.60)

root = None


def finish(name, material, bevel=0):
    obj = bpy.context.object
    obj.name = name
    if root:
        obj.parent = root
    obj.data.materials.append(material)
    if bevel:
        mod = obj.modifiers.new("Machined chamfers", "BEVEL")
        mod.width = bevel
        mod.segments = 2
        mod.harden_normals = True
        normal = obj.modifiers.new("Face normals", "WEIGHTED_NORMAL")
        normal.keep_sharp = True
    return obj


def box(name, xyz, size, material, bevel=0.025):
    bpy.ops.mesh.primitive_cube_add(size=1, location=xyz)
    obj = bpy.context.object
    for vertex in obj.data.vertices:
        vertex.co = Vector([vertex.co[i] * size[i] for i in range(3)])
    return finish(name, material, bevel)


def shaft(name, start, end, radius, material, sides=12):
    axis = Vector(end) - Vector(start)
    bpy.ops.mesh.primitive_cylinder_add(vertices=sides, radius=radius, depth=axis.length,
                                      location=(Vector(start) + Vector(end)) / 2)
    bpy.context.object.rotation_euler = axis.to_track_quat("Z", "Y").to_euler()
    return finish(name, material)


def label(body, xyz, size, material=legend, rotation=(pi / 2, 0, 0)):
    bpy.ops.object.text_add(location=xyz, rotation=rotation)
    obj = bpy.context.object
    obj.data.body = body
    obj.data.size = size
    if root:
        bpy.ops.object.convert(target="MESH")
    return finish(body, material)


def bolts(y, points):
    for x, z in points:
        shaft("Hex bolt", (x, y, z), (x, y - 0.042, z), 0.054, steel, 6)


def rim_z(name, x, y, z, radius, material):
    return shaft(name, (x, y, z - 0.06), (x, y, z + 0.06), radius, material, 12)


def base(width, accent):
    box("Forklift-compatible bed", (0, 0.04, 0.20), (width, 2.83, 0.34), iron, 0.06)
    box("Perimeter wear rail", (0, 0.04, 0.40), (width - 0.10, 2.70, 0.12), frame)
    for x in (-width * 0.35, width * 0.35):
        box("Skid opening", (x, -1.39, 0.19), (0.47, 0.06, 0.15), soot)
        box("Skid corner guard", (x, -1.39, 0.41), (0.59, 0.08, 0.08), accent)
    bolts(-1.42, [(-width * 0.44, 0.26), (width * 0.44, 0.26)])


def grille(x, y, z, count, space=0.14):
    for i in range(count):
        box("Recessed cooling slot", (x + (i - (count - 1) / 2) * space, y, z),
            (0.065, 0.045, 0.29), soot, 0.008)


def console(x, y, z, width, title, light):
    box("Sealed controls housing", (x, y, z), (width, 0.20, 0.38), soot)
    box("Program readout", (x - width * 0.14, y - 0.11, z), (width * 0.56, 0.045, 0.20), frame, 0.009)
    label(title, (x - width * 0.38, y - 0.14, z - 0.037), 0.10, light)
    for i in range(2):
        shaft("Program selector", (x + width * (0.22 + 0.16 * i), y - 0.10, z),
              (x + width * (0.22 + 0.16 * i), y - 0.16, z), 0.050, light if i == 0 else steel, 8)


def separator():
    base(2.93, teal)
    box("Pressure-rated spine", (0, 0.43, 2.51), (0.58, 1.40, 4.08), frame, 0.055)
    box("Upper service manifold", (0, 0.03, 4.48), (2.77, 2.37, 0.37), ceramic, 0.07)
    box("Top manifold cap", (0, 0.03, 4.72), (2.46, 2.11, 0.17), frame)
    for x, accent, light, name in [(-0.73, teal, cyan_light, "FEED"), (0.73, indigo, lime_light, "RINSE")]:
        shaft("Vertical lined separation tank", (x, 0.18, 0.65), (x, 0.18, 4.35), 0.63, accent)
        for z in (0.79, 1.37, 3.70, 4.20):
            rim_z("Gasketed circumferential collar", x, 0.18, z, 0.67, steel if z > 3 else iron)
        box("Sight channel back", (x, -0.46, 2.58), (0.56, 0.17, 1.98), soot)
        shaft("Visible fluid column", (x, -0.59, 1.78), (x, -0.59, 3.16), 0.074, light, 8)
        box("Sight channel pane", (x, -0.70, 2.58), (0.33, 0.035, 1.68), glass, 0.010)
        for i in range(7):
            box("Gauge graduations", (x + 0.21, -0.69, 1.87 + i * 0.23), (0.09, 0.02, 0.025), steel, 0)
        box("Color-keyed tank plate", (x, -0.57, 3.75), (0.47, 0.12, 0.28), iron)
        label(name, (x - 0.185, -0.64, 3.70), 0.14)
        shaft("Rear isolated outlet", (x, 0.60, 0.92), (x, 1.42, 0.92), 0.14, accent)
        shaft("Rear output flange", (x, 1.28, 0.92), (x, 1.45, 0.92), 0.21, steel)
        shaft("Top feed conduit", (x, 0.38, 4.48), (x, 0.38, 4.92), 0.17, accent)
    console(0, -0.97, 1.06, 1.07, "SEP", cyan_light)
    bolts(-1.16, [(-1.08, 4.48), (1.08, 4.48)])


def furnace():
    base(2.94, amber)
    box("Insulated rectangular furnace body", (0, 0.27, 2.48), (2.77, 2.19, 3.96), iron, 0.085)
    box("Refractory lid", (0, 0.28, 4.57), (2.62, 1.99, 0.30), ceramic, 0.07)
    for i in range(4):
        box("Lid heat rejection fin", (0, -0.44 + i * 0.43, 4.78), (2.24, 0.13, 0.16), steel)
    for x in (-1.06, 1.06):
        box("Machined ceramic door jamb", (x, -0.93, 2.75), (0.49, 0.21, 2.81), ceramic, 0.045)
        box("Hot-face guard rail", (x, -1.05, 2.75), (0.16, 0.11, 2.64), amber, 0.015)
    box("Chamber wall", (0, -0.89, 2.84), (1.54, 0.23, 1.65), soot)
    for i in range(5):
        x = (i - 2) * 0.23
        shaft("Visible crystal growth rail", (x, -1.04, 2.21), (x, -1.04, 3.42 - abs(i - 2) * 0.11),
              0.053, hot_light if i in (0, 4) else copper, 8)
    box("Smoked observation strip", (0, -1.107, 2.84), (1.40, 0.035, 1.50), glass)
    for z in (2.04, 3.63):
        box("Sealed viewing window crossbar", (0, -1.13, z), (1.63, 0.18, 0.12), steel)
    box("Extractable seed tray", (0, -1.08, 0.91), (1.58, 0.92, 0.23), frame, 0.04)
    box("Seed tray handle", (0, -1.52, 0.93), (0.85, 0.11, 0.14), steel)
    for x in (-0.43, 0.0, 0.43):
        box("Seed pocket", (x, -1.30, 1.04), (0.29, 0.26, 0.055), copper, 0.012)
    label("SEED", (-0.23, -1.582, 0.88), 0.13)
    console(0, -1.12, 1.63, 1.44, "CAST", hot_light)
    for z in (1.1, 1.55, 2.0, 2.45, 2.90, 3.35, 3.80):
        box("Right-side refractory cooling slot", (1.399, 0.63, z), (0.045, 1.08, 0.095), soot, 0.006)
    bolts(-1.10, [(x, z) for x in (-1.06, 1.06) for z in (1.47, 4.01)])


def laminator():
    base(4.94, indigo)
    box("Five-wide lateral press gantry", (0, 0.19, 2.64), (4.74, 2.48, 0.53), frame, 0.07)
    box("Central ram motor loft", (0, 0.19, 2.90), (1.66, 1.82, 0.20), iron)
    for x, accent, light, name in [(-1.68, amber, hot_light, "HOT"), (1.68, teal, cyan_light, "SINK")]:
        box("Interlocked feed box", (x, 0.17, 1.34), (1.34, 2.20, 1.77), ceramic, 0.055)
        box("Direction-coded drawer", (x, -1.01, 1.35), (1.18, 0.28, 1.30), accent, 0.039)
        box("Pulled drawer handle", (x, -1.20, 1.14), (0.70, 0.12, 0.12), steel)
        box("Hopper identification plate", (x, -1.18, 1.72), (0.84, 0.06, 0.28), iron)
        label(name, (x - 0.30, -1.219, 1.66), 0.16, light)
        for i in range(3):
            box("Drawer position stripe", (x - 0.18 + i * 0.18, -1.16, 0.86), (0.09, 0.035, 0.055), light, 0)
        bolts(-1.17, [(x + shift, z) for shift in (-0.48, 0.48) for z in (0.86, 1.88)])
    box("Press chamber backing", (0, 0.73, 1.48), (1.99, 0.34, 1.77), soot)
    for x in (-0.77, 0.77):
        shaft("Ground slide column", (x, -0.58, 0.65), (x, -0.58, 2.45), 0.091, steel)
        rim_z("Ram slide travel collar", x, -0.58, 1.89, 0.144, iron)
    shaft("Central compression cylinder", (0, -0.08, 1.61), (0, -0.08, 2.47), 0.30, steel)
    box("Ribbed pressure head", (0, -0.19, 1.58), (1.32, 1.26, 0.27), iron)
    for i in range(5):
        stripe = box("Pinch-point warning stripe", (-0.42 + i * 0.21, -0.83, 1.58),
                     (0.104, 0.025, 0.16), warning, 0.008)
        stripe.rotation_euler.y = -0.40
    for i, material in enumerate((steel, copper, amber, ceramic)):
        box("Layer witness sample", (0, -0.38, 0.74 + 0.09 * i), (1.25 - i * 0.11, 1.03, 0.092), material, 0.015)
    console(0, -1.07, 2.65, 1.38, "PRESS", cyan_light)
    grille(1.63, -1.07, 2.65, 5)
    grille(-1.63, -1.07, 2.65, 5)


def bench():
    base(2.94, green)
    box("Worktop pedestal", (0, 0.05, 0.79), (2.55, 2.35, 0.74), frame, 0.055)
    box("Inspection platen", (0, -0.02, 1.19), (2.82, 2.51, 0.26), ceramic, 0.047)
    box("Rear bulkhead", (0, 0.92, 2.07), (2.74, 0.59, 1.93), iron, 0.055)
    box("Capped splash guard", (0, 0.86, 2.93), (2.80, 0.65, 0.15), green)
    for x, light in [(-0.69, cyan_light), (0.69, lime_light)]:
        box("Opposed fixture slide", (x, -0.38, 1.41), (1.18, 1.48, 0.15), soot)
        for y in (-0.85, 0.08):
            box("Replaceable test clamp", (x, y, 1.67), (0.61, 0.29, 0.48), steel, 0.035)
            shaft("Fine-adjust leadscrew", (x, y, 1.76), (x, y - 0.27, 1.76), 0.078, copper, 8)
        box("Test coupon", (x, -0.42, 1.49), (0.59, 0.47, 0.12), copper if x < 0 else ceramic)
        box("Stage light recess", (x, 0.601, 2.70), (1.06, 0.08, 0.11), soot)
        box("Continuous test stage LED", (x, 0.55, 2.70), (0.88, 0.040, 0.041), light, 0.005)
        box("Stage analyzer display", (x, 0.57, 2.26), (1.02, 0.07, 0.43), frame)
        for i, h in enumerate((1, 2, 5, 3, 7, 5, 4, 2)):
            box("Analyzer column", (x - 0.37 + i * 0.10, 0.514, 2.10 + h * 0.020),
                (0.047, 0.021, h * 0.035), light, 0)
    console(0, -1.26, 0.89, 1.34, "TEST", lime_light)
    grille(-0.95, -1.14, 0.76, 3, 0.12)
    grille(0.95, -1.14, 0.76, 3, 0.12)
    bolts(-1.23, [(x, 1.17) for x in (-1.15, 1.15)])


def export_machine(filename, build):
    global root
    root = bpy.data.objects.new(filename, None)
    scene.collection.objects.link(root)
    build()
    bpy.ops.object.select_all(action="DESELECT")
    for obj in [root, *root.children]:
        obj.select_set(True)
    bpy.context.view_layer.objects.active = root
    bpy.ops.export_scene.gltf(filepath=str(OUT / (filename + ".glb")), export_format="GLB",
                             use_selection=True, export_apply=True, export_cameras=False,
                             export_lights=False, export_extras=True)
    model, root = root, None
    return model


concepts = [
    ("orbital_phase_separator", separator, "ORBITAL PHASE SEPARATOR", "LuV   /   3 x 3 x 5", cyan_light),
    ("orientation_casting_furnace", furnace, "ORIENTATION CASTING FURNACE", "LuV   /   3 x 3 x 5", hot_light),
    ("gradient_laminator", laminator, "GRADIENT LAMINATOR", "ZPM   /   5 x 3 x 3", cyan_light),
    ("cyclic_qualification_bench", bench, "CYCLIC QUALIFICATION BENCH", "LuV   /   3 x 3 x 3", lime_light),
]
models = [export_machine(filename, build) for filename, build, *_ in concepts]

view = Vector((8, -13, 8.5)).normalized()
bpy.ops.object.camera_add(location=view * 40)
camera = bpy.context.object
camera.rotation_euler = (-view).to_track_quat("-Z", "Y").to_euler()
camera.data.type = "ORTHO"
camera.data.ortho_scale = 15.8
scene.camera = camera
right = camera.rotation_euler.to_matrix() @ Vector((1, 0, 0))
up = camera.rotation_euler.to_matrix() @ Vector((0, 1, 0))


def area(name, xyz, target, power, color, size):
    bpy.ops.object.light_add(type="AREA", location=xyz)
    lamp = bpy.context.object
    lamp.name = name
    lamp.rotation_euler = (Vector(target) - Vector(xyz)).to_track_quat("-Z", "Y").to_euler()
    lamp.data.energy = power
    lamp.data.color = color
    lamp.data.shape = "DISK"
    lamp.data.size = size


for index, (model, (_, _, title, subtitle, light)) in enumerate(zip(models, concepts)):
    xpos = (-1 if index % 2 == 0 else 1) * 3.82
    ypos = (1 if index < 2 else -1) * 3.40
    target = right * xpos + up * (ypos + 0.38)
    height = 4.85 if index < 2 else 3.05
    model.location = target - Vector((0, 0, height / 2))
    box("Display plinth", model.location + Vector((0, 0, -0.10)), (5.3, 3.75, 0.19), floor, 0.11)
    area("Soft key", target + Vector((-3.8, -4.5, 6.9)), target, 800, (0.95, 0.96, 1), 5.0)
    area("Panel rim", target + Vector((3.5, 3.4, 6.0)), target, 620, (0.55, 0.72, 1), 4.0)
    area("Warm bounce", target + Vector((4.0, -3.0, 1.8)), target, 125, (1.0, 0.74, 0.53), 3.6)
    title_y = ypos - 3.32
    label(title, right * (xpos - 3.1) + up * title_y + view * 12, 0.28, preview_title, camera.rotation_euler)
    label(subtitle, right * (xpos - 3.1) + up * (title_y - 0.42) + view * 12, 0.21, light, camera.rotation_euler)


scene.world.use_nodes = True
background = scene.world.node_tree.nodes.get("Background")
background.inputs["Color"].default_value = (0.065, 0.118, 0.185, 1)
background.inputs["Strength"].default_value = 0.34
scene.render.engine = "CYCLES"
scene.cycles.samples = 10
scene.cycles.use_denoising = True
scene.render.resolution_x = 1320
scene.render.resolution_y = 1260
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"
scene.render.filepath = str(OUT / "machine_concepts.png")
bpy.ops.render.render(write_still=True)
