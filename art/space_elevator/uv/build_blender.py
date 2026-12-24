"""UV ground elevator study. Blender 5.3 --background --factory-startup
--python art/space_elevator/uv/build_blender.py -- --out <dir> --view all
"""
import argparse
from collections import defaultdict
from math import radians
from pathlib import Path
from random import Random
import sys

import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

# sRGB enamel / alloy swatches, metallic fraction, roughness.
PALETTE = {
    'steel':      ('83909a', .52, .44),
    'stainless':  ('b9c5c8', .60, .36),
    'tungsten':   ('4a5663', .56, .46),
    'titanium':   ('95a4b4', .54, .38),
    'grate':      ('58626b', .49, .49),
    'vent':       ('505f68', .47, .42),
    'frame':      ('636f78', .60, .42),
    'dark':       ('303c46', .49, .46),
    'red':        ('ba4530', .24, .42),
    'yellow':     ('edac32', .25, .40),
    'concrete':   ('98958a', .02, .83),
    'glass':      ('335661', .52, .18),
    'lamp':       ('ffda8e', .15, .27),
    'copper':     ('ae6840', .67, .40),
    'controller': ('47606a', .40, .40),
    'port':       ('637880', .55, .43),
    'ladder':     ('968068', .30, .44),
    'panel':      ('8296a0', .40, .43),
}


def rgb(hexcolor):
    def linear(v):
        return v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4
    return tuple(linear(c / 255) for c in bytes.fromhex(hexcolor))


def solid(name, color, metal=0., rough=.7):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*rgb(color), 1)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get('Principled BSDF')
    bsdf.inputs['Base Color'].default_value = mat.diffuse_color
    bsdf.inputs['Metallic'].default_value = metal
    bsdf.inputs['Roughness'].default_value = rough
    return mat, bsdf


def tile(key, color):
    """Paint a 32 px plate and a matching relief map, bottom row first."""
    random = Random('UV / ' + key)
    body = rgb(color)
    albedo, relief = [], []
    for y in range(32):
        for x in range(32):
            u, v = min(x, 31-x), min(y, 31-y)
            edge = min(u, v)
            paint, value, height = body, 1., .65
            if edge == 0:
                value, height = (.47 if x == 0 or y == 0 else .64), .22
            elif edge == 1:
                value, height = (1.22 if x == 1 or y == 30 else .86), .56
            if key == 'concrete':
                value = (.77 if edge == 0 else 1.) + random.uniform(-.11, .11)
                if random.random() < .035:
                    value *= .65
            elif key in ('grate', 'vent') and edge >= 4:
                slat = y % 4 if key == 'vent' else min(x % 5, y % 5)
                value, height = [(1.28, .73), (.76, .56), (.15, .16), (.18, .17)][min(3, slat)]
            elif key in ('frame', 'ladder') and u >= 5:
                value, height = .28, .25
                if (y % 8 in (3, 4) if key == 'ladder' else abs(u-v) < 2):
                    value, height = 1.25, .74
            elif key in ('lamp', 'glass') and edge >= 3:
                value = (1.2 if y > 14 else .87) + (.27 if (x+y) % 29 < 3 else 0)
                if key == 'lamp' and (x in (6, 25) or y in (7, 24)):
                    value = .19
                height = .5
            elif key in ('controller', 'panel', 'port') and edge >= 5:
                value, height = .2, .25
                if key == 'port':
                    radius = (x-15.5)**2 + (y-15.5)**2
                    if 38 < radius < 82:
                        paint, height, value = rgb('b7c3be'), .72, 1.
                    elif radius <= 38:
                        value = .08
                elif x in range(8, 24) and y in range(12, 23):
                    paint, value = rgb('4abccc'), (.68 if y % 3 else .42)
                    if x < 12 or y == 21:
                        value = 1.28
                elif y in (8, 9) and x in (8, 9, 13, 14, 21, 22):
                    paint, value = rgb('ffaf35'), 1.
            elif key not in ('lamp', 'glass', 'yellow', 'red', 'copper'):
                if edge == 5 and key in ('tungsten', 'titanium', 'dark'):
                    value, height = .63, .39
                elif edge >= 6 and key in ('tungsten', 'titanium', 'dark'):
                    value, height = .89, .53
                if key == 'stainless' and y in (6, 25) and u > 8:
                    value = .83
            if key != 'concrete' and u in (2, 3) and v in (2, 3):
                value, height = (1.36 if y in (3, 29) else .38), .82
            if edge <= 2 and random.random() < .04:
                paint, value = rgb('a0a4a0'), random.uniform(.6, 1.1)
            grain = random.uniform(-.045, .045)
            albedo.extend([min(1., channel * (value + grain)) for channel in paint] + [1.])
            relief.extend([height + grain * .7] * 3 + [1.])
    return albedo, relief


def plate(key):
    color, metal, rough = PALETTE[key]
    mat, shader = solid('UV | ' + key, color, metal, rough)
    nodes, link = mat.node_tree.nodes, mat.node_tree.links.new
    for i, pixels in enumerate(tile(key, color)):
        name = 'UV_' + key + ('_height' if i else '_albedo')
        image = bpy.data.images.new(name, 32, 32, alpha=False, float_buffer=True)
        image.colorspace_settings.name = 'Non-Color' if i else 'Linear Rec.709'
        image.pixels.foreach_set(pixels)
        image.update()
        image.pack()
        tex = nodes.new('ShaderNodeTexImage')
        tex.location = (-780, 380 - i * 340)
        tex.image, tex.interpolation = image, 'Closest'
        if i:
            bump = nodes.new('ShaderNodeBump')
            bump.location = (-430, -100)
            bump.inputs['Strength'].default_value = .44
            bump.inputs['Distance'].default_value = .026
            link(tex.outputs['Color'], bump.inputs['Height'])
            link(bump.outputs['Normal'], shader.inputs['Normal'])
        else:
            link(tex.outputs['Color'], shader.inputs['Base Color'])
            if key == 'lamp':
                link(tex.outputs['Color'], shader.inputs['Emission Color'])
                shader.inputs['Emission Strength'].default_value = 2.4
    return mat


def collection(name):
    group = bpy.data.collections.new(name)
    bpy.context.scene.collection.children.link(group)
    return group


# Each axis frame has U cross V = outward normal, in Blender XYZ.
FRAMES = (
    ((1,0,0), (0,1,0), (0,0,1)), ((-1,0,0), (0,-1,0), (0,0,1)),
    ((0,1,0), (-1,0,0), (0,0,1)), ((0,-1,0), (1,0,0), (0,0,1)),
    ((0,0,1), (1,0,0), (0,1,0)), ((0,0,-1), (-1,0,0), (0,1,0)),
)
UV = ((0,0), (1,0), (1,1), (0,1))


def structure(cells):
    by_group = defaultdict(list)
    for xyz, (material, group) in cells.items():
        by_group[group].append((*xyz, material))
    palette = {key: plate(key) for key in sorted({v[0] for v in cells.values()})}
    parent = collection('01   /   UV   •   Structural blocks')
    total = 0
    for group, blocks in sorted(by_group.items()):
        vertices, faces, slots, indices = {}, [], {}, []
        for x, y, z, key in blocks:
            for (dx, dz, dy), u, v in FRAMES:
                if (x+dx, y+dy, z+dz) in cells:
                    continue
                center = (x+dx*.5, z+dz*.5, y+.5+dy*.5)
                quad = []
                for i, j in UV:
                    pos = tuple(a + (i-.5)*b + (j-.5)*c for a, b, c in zip(center, u, v))
                    quad.append(vertices.setdefault(pos, len(vertices)))
                faces.append(quad)
                indices.append(slots.setdefault(key, len(slots)))
        if not faces:
            continue
        mesh = bpy.data.meshes.new(group)
        mesh.from_pydata(list(vertices), [], faces)
        for key in slots:
            mesh.materials.append(palette[key])
        mesh.polygons.foreach_set('material_index', indices)
        mesh.uv_layers.new(name='32px per block').data.foreach_set('uv', [0.,0.,1.,0.,1.,1.,0.,1.] * len(faces))
        mesh.update()
        obj = bpy.data.objects.new(group, mesh)
        obj['blocks'] = len(blocks)
        parent.objects.link(obj)
        total += len(faces)
    print(f'UV ground: {len(cells):,} blocks / {total:,} visible faces / {len(by_group)} groups', flush=True)


def apron():
    """Presentation surroundings are independent of the buildable structure."""
    stage = collection('80   /   Test apron   •   Presentation only')
    asphalt, shader = solid('Apron   /   basalt paving', '707780', .06, .75)
    nodes, link = asphalt.node_tree.nodes, asphalt.node_tree.links.new
    uv = nodes.new('ShaderNodeTexCoord')
    noise = nodes.new('ShaderNodeTexNoise')
    noise.inputs['Scale'].default_value = .45
    noise.inputs['Detail'].default_value = 5
    ramp = nodes.new('ShaderNodeValToRGB')
    ramp.color_ramp.elements[0].color = (*rgb('515962'), 1)
    ramp.color_ramp.elements[1].color = (*rgb('8d9195'), 1)
    link(uv.outputs['Object'], noise.inputs['Vector'])
    link(noise.outputs['Fac'], ramp.inputs['Fac'])
    link(ramp.outputs[0], shader.inputs['Base Color'])
    uv.location, noise.location, ramp.location = (-1100, 80), (-900, 80), (-620, 80)
    # Match the distant yard to the sky without putting volume fog on the steel.
    distance = nodes.new('ShaderNodeVectorMath')
    distance.operation = 'LENGTH'
    fade = nodes.new('ShaderNodeMapRange')
    fade.interpolation_type = 'SMOOTHERSTEP'
    fade.inputs['From Min'].default_value = 56
    fade.inputs['From Max'].default_value = 330
    link(uv.outputs['Object'], distance.inputs[0])
    link(distance.outputs['Value'], fade.inputs['Value'])
    link(fade.outputs['Result'], shader.inputs['Emission Strength'])
    shader.inputs['Emission Color'].default_value = (.47, .52, .57, 1)
    distance.location, fade.location = (-910, -320), (-620, -320)
    seam, _ = solid('Apron   /   expansion joints', '333b41')
    safety, _ = solid('Apron   /   faded ochre', 'd9a444')
    white, _ = solid('Apron   /   chalk', 'bcbdaf')
    layers = defaultdict(list)

    def paint(mat, x, z, width, depth, h, skew=0):
        layers[mat].append([(x+(a-.5)*width+skew*(b-.5), z+(b-.5)*depth, h) for a, b in UV])

    paint(asphalt, 0, 0, 2500, 2500, -.032)
    for n in range(-15, 16):
        d = n*8 + 4
        paint(seam, d, 0, .037, 245, -.027)
        paint(seam, 0, d, 245, .037, -.027)
    for side in (-1, 1):
        for rotate in (False, True):
            def stripe(x, z, w, d, mat=safety):
                if rotate:
                    paint(mat, side*z, x, d, w, -.014)
                else:
                    paint(mat, x, side*z, w, d, -.014)
            for begin in (-1, 1):
                stripe(begin*17, 29, 24, .17)
                stripe(begin*17, 29.40, 24, .055)
                stripe(begin*5, 52, .13, 46, white)
                stripe(begin*4.48, 31, .72, .22, white)
            for n in range(8):
                stripe(0, 35+n*5.4, .12, 2.4, white)
        for n in range(12):
            paint(safety, side*(12.2+n*1.06), -30.5, .52, 1.12, -.012, .75*side)
    for mat, quads in layers.items():
        mesh = bpy.data.meshes.new(mat.name)
        mesh.from_pydata([v for quad in quads for v in quad], [],
                         [tuple(range(i, i+4)) for i in range(0, 4*len(quads), 4)])
        mesh.materials.append(mat)
        stage.objects.link(bpy.data.objects.new(mat.name, mesh))


def aim(obj, location, target):
    obj.location = location
    obj.rotation_euler = (Vector(target) - Vector(location)).to_track_quat('-Z', 'Y').to_euler()


def lighting(scene):
    stage = collection('90   /   Photography')
    world = bpy.data.worlds.new('High overcast • north light')
    scene.world, world.use_nodes = world, True
    nodes, link = world.node_tree.nodes, world.node_tree.links.new
    coord = nodes.new('ShaderNodeTexCoord')
    axes = nodes.new('ShaderNodeSeparateXYZ')
    remap = nodes.new('ShaderNodeMapRange')
    remap.inputs['From Min'].default_value = -.36
    remap.inputs['From Max'].default_value = .01
    gradient = nodes.new('ShaderNodeValToRGB')
    gradient.color_ramp.elements[0].color = (.15, .30, .53, 1)
    gradient.color_ramp.elements[1].color = (1.12, 1.24, 1.35, 1)
    bg = nodes.get('Background')
    bg.inputs['Strength'].default_value = .65
    link(coord.outputs['Normal'], axes.inputs[0])
    link(axes.outputs['Z'], remap.inputs['Value'])
    link(remap.outputs[0], gradient.inputs[0])
    link(gradient.outputs[0], bg.inputs[0])
    for i, node in enumerate((coord, axes, remap, gradient)):
        node.location = (-1230+i*240, 40)
    for name, typ, pos, target, energy, size, color in (
            ('01  /  Afternoon sun', 'SUN', (-65, -61, 76), (0,0,0), 3.7, 6, (1.,.88,.72)),
            ('02  /  Winch bounce', 'AREA', (18,-56,22), (0,-21,9), 22500, 32, (.82,.93,1.)),
            ('03  /  Roof rim', 'AREA', (48,32,70), (0,0,33), 69000, 38, (.75,.86,1.))):
        data = bpy.data.lights.new(name, typ)
        data.energy, data.color = energy, color
        if typ == 'SUN':
            data.angle = radians(size)
        else:
            data.shape, data.size = 'DISK', size
        obj = bpy.data.objects.new(name, data)
        stage.objects.link(obj)
        aim(obj, pos, target)
    return stage


def cameras(stage, cells):
    # Fit the actual occupied columns, allowing the traction lines to run
    # through the top edge. The detail camera looks into the east drum bay.
    extremes = {}
    for x, y, z in cells:
        lo, hi = extremes.get((x,z), (y, y+1))
        extremes[x,z] = min(lo, y), max(hi, y+1)
    corners = [Vector((x+dx, z+dz, y)) for (x,z), ends in extremes.items()
               for y in ends for dx in (-.5,.5) for dz in (-.5,.5)]
    height = max(v.z for v in corners)
    cameras = {}
    for name, pos, target, width, pixels in (
            ('hero', (53,-131,22), (0,0,.48*height), 2144, 1920),
            ('overview', (-96,-129,144), (0,0,.44*height), 2160, 1920),
            ('detail', (23.1,-43.5,12.4), (18,-23.7,9.96), 2304, 1620)):
        data = bpy.data.cameras.new(name)
        data.clip_end = 3000
        data.sensor_fit = 'HORIZONTAL'
        obj = bpy.data.objects.new('UV   /   ' + name, data)
        stage.objects.link(obj)
        aim(obj, pos, target)
        data.lens = 42.
        if name != 'detail':
            local = obj.rotation_euler.to_matrix().transposed()
            coords = [local @ (v - obj.location) for v in corners]
            limit = max(max(abs(v.x), abs(v.y)*width/pixels) / -v.z for v in coords)
            data.lens = .90 * data.sensor_width / (2*limit)
        cameras[name] = obj, width, pixels
    return cameras


def cycles(scene, draft):
    scene.render.engine = 'CYCLES'
    scene.cycles.samples = 4 if draft else 40
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 4
    scene.cycles.diffuse_bounces = 2
    scene.cycles.glossy_bounces = 2
    scene.cycles.sample_clamp_indirect = 5.
    scene.render.resolution_percentage = 40 if draft else 100
    scene.render.image_settings.file_format = 'PNG'
    scene.render.image_settings.color_mode = 'RGB'
    scene.view_settings.view_transform = 'AgX'
    scene.view_settings.look = 'AgX - Medium High Contrast'
    prefs = bpy.context.preferences.addons['cycles'].preferences
    for api in ('OPTIX', 'CUDA', 'HIP', 'METAL', 'ONEAPI'):
        try:
            prefs.compute_device_type = api
        except TypeError:
            continue
        prefs.refresh_devices()
        if any(d.type == api for d in prefs.devices):
            for device in prefs.devices:
                device.use = device.type == api
            scene.cycles.device = 'GPU'
            print('UV ground: Cycles', api, flush=True)
            break


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--view', choices=('hero', 'overview', 'detail', 'all'), default='all')
    parser.add_argument('--draft', action='store_true')
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.preferences.filepaths.save_version = 0
    scene = bpy.context.scene
    scene.name = 'X-60   /   UV ground terminal'
    scene.unit_settings.system = 'METRIC'
    scene.unit_settings.length_unit = 'METERS'
    import core
    cells = core.cells()
    structure(cells)
    if (HERE / 'mechanics.py').is_file():
        import mechanics
        if hasattr(mechanics, 'build'):
            mechanics.build()
    apron()
    views = cameras(lighting(scene), cells)
    cycles(scene, args.draft)
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == 'VIEW_3D':
                space = area.spaces.active
                space.region_3d.view_perspective = 'CAMERA'
                space.clip_end = 3500
                space.overlay.show_overlays = False
                space.shading.color_type = 'MATERIAL'
    for name in (views if args.view == 'all' else [args.view]):
        scene.camera, scene.render.resolution_x, scene.render.resolution_y = views[name]
        scene.render.filepath = str(out / (name + '.png'))
        if name == 'hero' or args.view != 'all':
            bpy.ops.wm.save_as_mainfile(filepath=str(out / 'uv-ground.blend'), compress=True)
        bpy.ops.render.render(write_still=True)


if __name__ == '__main__':
    main()
