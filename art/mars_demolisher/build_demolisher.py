"""Regenerate the Mars Demolisher source model, textures and GLB.

Blender background usage:
    blender --background --factory-startup --python art/mars_demolisher/build_demolisher.py

Produces mars_demolisher.blend and mars_demolisher.glb next to this script.
Grounded on Factorio: Space Age "Demolisher" (Vulcanus): giant segmented centipede,
armoured plates, no eyes, toothed jaws, basalt body with glowing magma seams.
Style: Minecraft pixel / block-built (many cubes), rigid per-segment skinning.
"""

import math
from pathlib import Path

import bpy
import numpy as np
from mathutils import Vector

SOURCE = Path(__file__).resolve().parent
SEGMENTS = 12
SEG_PITCH = 1.02
HEAD_Y = 5.6


# ---------------------------------------------------------------- materials
def material(name, color, rough, metal, emit_strength=0.0):
    mat = bpy.data.materials.get(name) or bpy.data.materials.new(name)
    mat.use_nodes = True
    bsdf = next(n for n in mat.node_tree.nodes if n.type == 'BSDF_PRINCIPLED')
    bsdf.inputs['Base Color'].default_value = (*color, 1.0)
    bsdf.inputs['Roughness'].default_value = rough
    bsdf.inputs['Metallic'].default_value = metal
    if emit_strength:
        bsdf.inputs['Emission Color'].default_value = (*color, 1.0)
        bsdf.inputs['Emission Strength'].default_value = emit_strength
    return mat


def pixel_texture(name, seed, base, kind, size=64):
    rng = np.random.default_rng(seed)
    col = np.tile(np.array(base, dtype=np.float32), (size, size, 1))
    col += rng.normal(0, 0.045, (size, size, 1))
    if kind == 'rock':
        for _ in range(9):
            x, y = int(rng.integers(0, size)), int(rng.integers(0, size))
            for k in range(int(rng.integers(8, 26))):
                col[(y + k // 4) % size, (x + k) % size] *= 0.45
        spark = rng.random((size, size, 1)) > 0.97
        col = np.where(spark, np.minimum(1.0, col + 0.18), col)
    elif kind == 'armor':
        for _ in range(5):
            x0, y0 = int(rng.integers(0, size - 16)), int(rng.integers(0, size - 16))
            w, h = int(rng.integers(8, 18)), int(rng.integers(6, 14))
            col[y0:y0 + h, x0:x0 + w] *= 0.7
            col[y0:y0 + 1, x0:x0 + w] = np.minimum(1.0, col[y0:y0 + 1, x0:x0 + w] + 0.12)
        scratch = rng.random((size, size, 1)) > 0.9
        col = np.where(scratch, col * 0.6, col)
    elif kind == 'magma':
        band = np.linspace(0, 1, size).reshape(1, size)
        col[..., 0] = np.clip(0.95 + 0.05 * rng.normal(0, 1, (size, size)), 0, 1)
        col[..., 1] = np.clip(0.30 + 0.25 * np.abs(np.sin(band * 6.28 * 2)) + rng.normal(0, 0.05, (size, size)), 0, 1)
        col[..., 2] = np.clip(0.03 + rng.normal(0, 0.02, (size, size)), 0, 1)
        crust = rng.random((size, size, 1)) > 0.8
        col = np.where(crust, col * 0.35, col)
    col = np.clip(col, 0.0, 1.0)
    px = np.zeros((size, size, 4), np.float32)
    px[..., 3] = 1.0
    px[..., :3] = col
    img = bpy.data.images.get(name) or bpy.data.images.new(name, size, size)
    img.pixels.foreach_set(px.ravel())
    img.pack()
    return img


def wire_texture(mat, img, emissive=False):
    tree = mat.node_tree
    bsdf = next(n for n in tree.nodes if n.type == 'BSDF_PRINCIPLED')
    for node in list(tree.nodes):
        if node.type == 'TEX_IMAGE':
            tree.nodes.remove(node)
    tex = tree.nodes.new('ShaderNodeTexImage')
    tex.image = img
    tex.interpolation = 'Closest'
    tex.location = (-420, 0)
    tree.links.new(tex.outputs['Color'], bsdf.inputs['Base Color'])
    if emissive:
        tree.links.new(tex.outputs['Color'], bsdf.inputs['Emission Color'])


# ---------------------------------------------------------------- geometry
def build():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.preferences.filepaths.save_version = 0

    mats = [
        material('Basalt', (0.24, 0.21, 0.19), 0.85, 0.05),
        material('Armor', (0.11, 0.095, 0.09), 0.60, 0.25),
        material('Magma', (0.90, 0.25, 0.05), 0.50, 0.0, emit_strength=7.0),
    ]
    col = bpy.data.collections.new('MarsDemolisher')
    bpy.context.scene.collection.children.link(col)
    parts = []

    def cube(loc, size, bone, mi=0, rot=None):
        bpy.ops.mesh.primitive_cube_add(size=1.0, location=loc)
        obj = bpy.context.active_object
        bpy.ops.object.select_all(action='DESELECT')
        obj.select_set(True)
        bpy.context.view_layer.objects.active = obj
        obj.scale = size
        if rot:
            obj.rotation_euler = rot
        bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)
        for owner in list(obj.users_collection):
            owner.objects.unlink(obj)
        col.objects.link(obj)
        obj.data.materials.append(mats[mi])
        obj.vertex_groups.new(name=bone).add(list(range(len(obj.data.vertices))), 1.0, 'REPLACE')
        parts.append(obj)
        return obj

    for i in range(SEGMENTS):
        y = HEAD_Y - i * SEG_PITCH
        t = i / (SEGMENTS - 1)
        w, h, zc = 2.7 - 1.0 * t, 1.5 - 0.45 * t, 0.95 - 0.15 * t
        bone = 'Spine%d' % (i + 1)
        if i < SEGMENTS - 1:
            cube((0, y - 0.51, zc), (w * 0.92, 0.13, h * 0.6), bone, 2)  # magma seam first, exposed
        cube((0, y, zc), (w, 0.9, h), bone, 0)
        cube((0, y, zc + h * 0.5), (w * 0.8, 0.66, 0.32), bone, 1)
        for sx in (1, -1):
            cube((sx * (w * 0.5 - 0.03), y, zc), (0.32, 0.8, h * 0.76), bone, 1)
            leg = 'Leg%d_%s' % (i + 1, 'L' if sx > 0 else 'R')
            cube((sx * (w * 0.5 + 0.42), y, zc - 0.35), (0.32, 0.4, 1.15), leg, 0)
            cube((sx * (w * 0.5 + 0.42), y - 0.26, 0.06), (0.42, 0.5, 0.16), leg, 1)

    hy = HEAD_Y + 1.25
    cube((0, hy, 1.05), (3.0, 1.9, 1.7), 'Head', 0)
    cube((0, hy, 1.85), (2.2, 1.2, 0.5), 'Head', 1)
    for sx in (1, -1):
        cube((sx * 0.85, hy + 1.55, 0.75), (0.55, 1.9, 0.55), 'Jaw', 1, rot=(0, 0, sx * 0.28))
        cube((sx * 0.85, hy + 2.35, 0.78), (0.4, 0.5, 0.4), 'Jaw', 1, rot=(0, 0, sx * 0.28))
    cube((0, HEAD_Y - SEGMENTS * SEG_PITCH - 0.35, 0.9), (0.9, 1.1, 0.7), 'Spine%d' % SEGMENTS, 0)

    bpy.ops.object.select_all(action='DESELECT')
    for obj in parts:
        obj.select_set(True)
    bpy.context.view_layer.objects.active = parts[0]
    bpy.ops.object.join()
    body = bpy.context.active_object
    body.name = 'MarsDemolisher'

    # UV0
    bpy.context.view_layer.objects.active = body
    bpy.ops.object.mode_set(mode='EDIT')
    bpy.ops.mesh.select_all(action='SELECT')
    bpy.ops.uv.smart_project(angle_limit=1.15, island_margin=0.02)
    bpy.ops.object.mode_set(mode='OBJECT')

    # Armature: root + spine chain + per-segment legs + head/jaw
    arm_data = bpy.data.armatures.new('DemolisherRig')
    arm = bpy.data.objects.new('DemolisherRig', arm_data)
    col.objects.link(arm)
    bpy.context.view_layer.objects.active = arm
    bpy.ops.object.mode_set(mode='EDIT')
    edit = arm_data.edit_bones

    def bone(name, head, tail, parent=None):
        b = edit.new(name)
        b.head, b.tail = Vector(head), Vector(tail)
        if parent and parent in edit:
            b.parent = edit[parent]
        return b

    bone('Root', (0, 0, 0), (0, 0, 0.7))
    prev = 'Root'
    for i in range(SEGMENTS):
        y = HEAD_Y - i * SEG_PITCH
        t = i / (SEGMENTS - 1)
        zc, w = 0.95 - 0.15 * t, 2.7 - 1.0 * t
        name = 'Spine%d' % (i + 1)
        bone(name, (0, y + 0.45, zc), (0, y - 0.45, zc), prev)
        prev = name
        for sx, suf in ((1, 'L'), (-1, 'R')):
            bone('Leg%d_%s' % (i + 1, suf), (sx * w * 0.5, y, zc), (sx * (w * 0.5 + 0.42), y - 0.26, 0.05), name)
    bone('Head', (0, HEAD_Y + 1.0, 1.0), (0, HEAD_Y + 1.7, 0.95), 'Spine1')
    bone('Jaw', (0, HEAD_Y + 1.7, 0.8), (0, HEAD_Y + 2.6, 0.8), 'Head')
    bpy.ops.object.mode_set(mode='OBJECT')

    # Rigid bind by matching vertex-group names
    bpy.ops.object.select_all(action='DESELECT')
    body.select_set(True)
    arm.select_set(True)
    bpy.context.view_layer.objects.active = arm
    bpy.ops.object.parent_set(type='ARMATURE_NAME')

    # Pixel textures
    wire_texture(bpy.data.materials['Basalt'], pixel_texture('BasaltTex', 1, (0.24, 0.21, 0.19), 'rock'))
    wire_texture(bpy.data.materials['Armor'], pixel_texture('ArmorTex', 2, (0.11, 0.095, 0.09), 'armor'))
    wire_texture(bpy.data.materials['Magma'], pixel_texture('MagmaTex', 3, (0.90, 0.25, 0.05), 'magma'), emissive=True)

    return body, arm


def animate(arm):
    """Idle breathing and a travelling-wave crawl. Phase shifts per segment make the ripple."""
    arm.animation_data_create()
    for action in list(bpy.data.actions):
        bpy.data.actions.remove(action)

    def clear_pose():
        for pb in arm.pose.bones:
            pb.rotation_mode = 'XYZ'
            pb.rotation_euler = (0, 0, 0)
            pb.location = (0, 0, 0)

    def make(name, frames, amp_spine, amp_leg, head_amp, phase):
        clear_pose()
        action = bpy.data.actions.new(name)
        action.use_fake_user = True
        arm.animation_data.action = action
        for f in range(1, frames + 1):
            ph = 2 * math.pi * (f - 1) / frames
            for i in range(SEGMENTS):
                spine = arm.pose.bones['Spine%d' % (i + 1)]
                spine.rotation_mode = 'XYZ'
                spine.rotation_euler[0] = math.sin(ph + i * phase) * amp_spine
                spine.keyframe_insert('rotation_euler', frame=f)
                for suf, off in (('L', 0.0), ('R', math.pi)):
                    leg = arm.pose.bones['Leg%d_%s' % (i + 1, suf)]
                    leg.rotation_mode = 'XYZ'
                    leg.rotation_euler[0] = math.sin(ph + i * phase + off) * amp_leg
                    leg.rotation_euler[2] = math.sin(ph + i * phase + off) * amp_leg * 0.4
                    leg.keyframe_insert('rotation_euler', frame=f)
            head = arm.pose.bones['Head']
            head.rotation_mode = 'XYZ'
            head.rotation_euler[0] = math.sin(ph) * head_amp
            head.keyframe_insert('rotation_euler', frame=f)
        return action

    make('Idle', 72, 0.03, 0.02, 0.05, 0.5)
    make('Walk', 36, 0.16, 0.34, 0.10, 0.72)
    arm.animation_data.action = bpy.data.actions['Walk']


def export(body, arm):
    bpy.ops.object.select_all(action='DESELECT')
    body.select_set(True)
    arm.select_set(True)
    bpy.context.view_layer.objects.active = body
    bpy.ops.export_scene.gltf(
        filepath=str(SOURCE / 'mars_demolisher.glb'),
        export_format='GLB',
        use_selection=True,
        export_apply=False,
        export_animations=True,
        export_animation_mode='ACTIONS',
        export_yup=True,
    )
    bpy.ops.wm.save_as_mainfile(filepath=str(SOURCE / 'mars_demolisher.blend'))


body, arm = build()
print('DEMOLISHER verts=%d faces=%d bones=%d verts_dims=%s' % (
    len(body.data.vertices), len(body.data.polygons), len(arm.data.bones),
    '[%.2f,%.2f,%.2f]' % tuple(body.dimensions)))
animate(arm)
export(body, arm)
print('DEMOLISHER DONE', SOURCE)
