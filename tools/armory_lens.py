"""Rebuild the animated optical crown with blender -b --factory-startup -P tools/armory_lens.py."""
import bpy
from math import sin, cos, tau
from pathlib import Path

out = Path(__file__).resolve().parents[1] / 'armory/common/src/main/resources/assets/mrarmory/models/solar_crown.glb'
bpy.ops.wm.read_factory_settings(use_empty=True)


def finish(name, metal):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    bs = m.node_tree.nodes.get("Principled BSDF")
    bs.inputs['Metallic'].default_value = metal
    bs.inputs['Roughness'].default_value = .43
    im = bpy.data.images.load(str(out.parent.parent / "textures/entity/optics" / (name + ".png")))
    im.pack()
    texture = m.node_tree.nodes.new('ShaderNodeTexImage')
    texture.image = im
    texture.interpolation = "Closest"
    m.node_tree.links.new(texture.outputs['Color'], bs.inputs['Base Color'])
    return m


shell = finish("white", .38)
rail = finish("dark", .7)
lens = finish("lamp", .12)
mark = finish("amber", .26)


def piece(m):
    ob = bpy.context.object
    ob.data.materials.append(m)
    return ob


def pad(angle, radius, height, dims, mat):
    bpy.ops.mesh.primitive_cube_add(size=1, location=(radius*cos(angle),radius*sin(angle),height))
    ob = piece(mat)
    ob.dimensions = dims
    ob.rotation_euler.z = angle
    # Box UVs in local coordinates, 128 texels per full block. Do not fit square decals to slivers.
    uv = ob.data.uv_layers.active.data
    for face in ob.data.polygons:
        i,j = [k for k,n in enumerate(face.normal) if abs(n)<.5]
        for idx in face.loop_indices:
            p = ob.data.vertices[ob.data.loops[idx].vertex_index].co
            uv[idx].uv = (.5+p[i]*dims[i]*4, .5+p[j]*dims[j]*4)


for z, r, tube, mat in [(0, .199, .024, rail), (.034, .19, .011, lens), (.055, .187, .014, shell),
                        (.013, .14, .011, rail), (.038, .126, .008, lens)]:
    bpy.ops.mesh.primitive_torus_add(major_segments=32, minor_segments=6, major_radius=r, minor_radius=tube,
                                    location=(0,0,z))
    torus = piece(mat)
    # Integer repeat count closes the major seam. Scale the minor axis by the actual tube circumference.
    for loop in torus.data.uv_layers.active.data:
        loop.uv.x *= round(tau*r*4)
        loop.uv.y = .5+(loop.uv.y-.5)*tau*tube*4
for i in range(12):
    a = i*tau/12
    pad(a,.192,.04,(.069,.065,.085),shell if i%3 else rail)
    pad(a,.192,.085,(.03,.04,.009),rail if i%3 else mark)
    if not i%3:
        pad(a,.154,.012,(.05,.042,.046),rail)
        pad(a,.122,.046,(.024,.033,.083),lens)
bpy.ops.object.select_all(action='SELECT')
bpy.context.view_layer.objects.active = bpy.context.selected_objects[0]
bpy.ops.object.join()
bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
bpy.context.object.name = "Optical crown"
bpy.ops.export_scene.gltf(filepath=str(out), export_format='GLB',export_yup=True)
