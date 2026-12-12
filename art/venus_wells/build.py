"""blender -b --factory-startup -t 2 --python build.py. Bake the Blender parts to native ModelPart layers."""
from pathlib import Path
from math import radians
import bpy

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]/'forge-1.20.1-47.4.29-mdk/src/main'
JAVA = ROOT/'java/cn/minerealms/ImmersiveAstra/venus/WellMeshes.java'
NAMES = ['well_patrol','light_gatherer','silent_priest','echo_guard','blind_prelate','mirror_moth','rift_borer','well_listener']

def rig(kind):
    parts = {}
    def joint(name, xyz, *boxes):
        parts[name]=(xyz,list(boxes))
        return parts[name][1]

    if kind<=4:
        head=joint('head',(0,1,0),(0,-4,-7,-4,8,7,8),(2,-5,-9,-5,10,2,10))
        if kind<2:
            head.extend([(6,-4,-6,-5,8,4,1),(7,-3,-5,-6,2,1,1),(7,1,-5,-6,2,1,1),
                         (1,-2,-2,-5,4,2,1),(2,-1,-2,-6,2,1,1)])
        body=joint('body',(0,1,0),(0,-4,0,-3,8,12,6),(1,-5,8,-4,10,3,8),
                   (2,-1,1,-4,2,7,1),(3,-1,3,-5,2,2,1))
        if kind==0:
            head.extend([(3,-1,-5,-6,2,1,1),(1,-1,-12,-3,2,3,6),(2,-1,-10,-5,2,1,2)])
        if kind==1:
            head.extend([(5,-4,-6,-7,4,4,1),(3,-3,-5,-8,2,2,1),(1,4,-7,-2,2,5,4)])
            body.append((4,-3,1,3,6,8,3))
        if kind==2:
            head.extend([(1,-4,-11,-3,8,2,7),(1,-3,-13,-2,6,2,5),(3,-1,-11,-4,2,2,1),
                         (6,-4,-7,-5,8,7,1),(3,-3,-5,-6,6,1,1),(5,-1,-4,-6,2,4,1)])
            body.extend([(1,-5,11,-4,10,8,8),(2,-1,11,-5,2,8,1)])
        if kind==3:
            head.extend([(1,-4,-5,-5,8,5,1),(3,-2,-5,-6,4,1,1),(2,-1,-10,-4,2,4,8)])
        if kind==4:
            head.extend([(6,-4,-6,-5,8,6,1),(3,-1,-6,-6,2,5,1),(7,-1,-4,-7,2,1,1)])
            body.extend([(1,-6,10,-4,12,11,8),(5,-2,10,-5,4,10,1),(3,-1,11,-6,2,8,1)])
            joint('halo',(0,-5,4),(5,-10,-8,0,20,1,2),(5,-10,7,0,20,1,2),
                  (5,-10,-7,0,1,14,2),(5,9,-7,0,1,14,2),(3,-2,-10,-1,4,4,3))
        for sign,side in [(-1,'right'),(1,'left')]:
            arm=joint(side+'_arm',(6*sign,3,0),(0,-2,-1,-2,4,7,4),(1,-2,8,-2,4,3,4),(2,-2,6,-3,4,2,5))
            if kind in [0,3,4]:
                arm.extend([(2,-3,-3,-3,6,4,6),(1,-2,-2,-4,4,2,1),(3,-1,-2,-5,2,2,1)])
            joint(side+'_leg',(2*sign,13,0),(1,-2,0,-2,4,8,4),(4,-2,8,-3,4,3,5))
            if kind in [0,2,4]:
                head.append((5,5*sign-1,-11,-1,2,6,2))
            if kind==4:
                head.append((3,7*sign-1,-13,0,2,5,2))
    if kind==5:
        joint('body',(0,14,0),(1,-2,-2,-5,4,4,11),(3,-2,-1,-6,4,2,1),(2,-1,-1,6,2,2,4),
              (6,-2,-1,-7,1,1,1),(6,1,-1,-7,1,1,1),(7,-1,-1,-7,2,1,1))
        for sign,side in [(-1,'right'),(1,'left')]:
            wing=joint(side,(sign,14,0))
            for i,(span,z) in enumerate([(11,-6),(9,-1),(6,4)]):
                x=-span if sign<0 else 0
                wing.extend([(0,x,0,z,span,1,4),(2,x,-1,z,span,1,1),
                             (3,x if sign<0 else span-2,-1,z+1,2,1,3),
                             (3,x+span//2-1,-1,z+1,3,1,2),(1,x+span//2,-2,z+2,1,1,1)])
            wing.append((5,sign*2,-3,-10,1,1,5))
    if kind==6:
        for i in range(5):
            w=5-i//2
            joint('segment'+str(i),(0,20,-7+i*4),(1,-w,0,-2,2*w,3,4),
                  (0,-w,-4,-2,2*w,4,3),(3,-w,-2,-3,2*w,1,1),(2,-1,-6,-1,2,2,2),
                  (4,-w-2,1,-2,2,3,2),(4,w,1,-2,2,3,2))
        joint('jaw',(0,20,-9),(2,-4,-1,-3,2,3,3),(2,2,-1,-3,2,3,3),(7,-1,-2,-2,2,1,1))
    if kind==7:
        joint('core',(0,9,0),(3,-4,-4,-4,8,8,8),(6,-3,-3,-5,6,6,1),(7,-1,-2,-6,2,4,1))
        for i in range(4):
            joint('shell'+str(i),(0,9,0),(0,-4,-8,6,8,15,3),(2,-4,-8,5,8,2,5),
                  (3,-1,-5,9,2,8,1),(2,-2,7,6,4,3,2))
        joint('crown',(0,-2,0),(2,-5,-1,-5,10,2,10),(3,-3,-3,-3,6,2,6))
    return parts

def point(x,y,z):
    return (x/16,z/16,-y/16)

def cuboid(parent, material, spec):
    tint,x,y,z,w,h,d=spec
    u,v=(tint%2)*64,(tint//2)*32
    assert 2*(w+d)<=64 and h+d<=32
    verts=[point(x+dx*w,y+dy*h,z+dz*d) for dx,dy,dz in
           [(0,0,0),(1,0,0),(1,1,0),(0,1,0),(0,0,1),(1,0,1),(1,1,1),(0,1,1)]]
    faces=[((1,0,3,2),d,d,w,h),((4,5,6,7),2*d+w,d,w,h),((0,4,7,3),0,d,d,h),
           ((5,1,2,6),d+w,d,d,h),((5,4,0,1),d,0,w,d),((2,3,7,6),d+w,0,w,d)]
    mesh=bpy.data.meshes.new(parent.name)
    mesh.from_pydata(verts,[],[f[0] for f in faces])
    uv=mesh.uv_layers.new()
    for face,(_,s,t,a,b) in zip(mesh.polygons,faces):
        for i,(du,dv) in zip(face.loop_indices,[(a,0),(0,0),(0,b),(a,b)]):
            uv.data[i].uv=((u+s+du)/128,1-(v+t+dv)/128)
    obj=bpy.data.objects.new(parent.name+'.part',mesh)
    obj.parent=parent
    obj['uv']=[u,v]
    mesh.materials.append(material)
    bpy.context.collection.objects.link(obj)

def build(index,name):
    img=bpy.data.images.load(str(ROOT/'resources/assets/immersiveastra/textures/entity'/f'{name}.png'))
    img.pack()
    mat=bpy.data.materials.new(name)
    mat.use_nodes=True
    tex=mat.node_tree.nodes.new('ShaderNodeTexImage')
    tex.image=img
    tex.interpolation='Closest'
    mat.node_tree.links.new(tex.outputs['Color'],mat.node_tree.nodes.get('Principled BSDF').inputs['Base Color'])
    scene=bpy.context.scene
    actor=bpy.data.objects.new(name,None)
    bpy.context.collection.objects.link(actor)
    actor.location=((index%4)*2.8,(index//4)*3,1.5)
    result=['    private static LayerDefinition '+name+'() {','        var mesh = new MeshDefinition();','        var root = mesh.getRoot();']
    for key,(pivot,boxes) in rig(index).items():
        joint=bpy.data.objects.new(name+'.'+key,None)
        bpy.context.collection.objects.link(joint)
        joint.parent=actor
        joint.location=point(*pivot)
        for box in boxes:
            cuboid(joint, mat, box)
        if key.startswith('shell'):
            joint.rotation_euler.z=int(key[-1])*1.5707963
        if 'arm' in key or key in ['left','right'] or key.startswith('shell'):
            axis=0 if 'arm' in key or key.startswith('shell') else 1
            for frame,angle in [(1,0),(20,32),(40,0)]:
                joint.rotation_euler[axis]=radians(angle*(-1 if key.startswith('left') else 1))
                joint.keyframe_insert(data_path='rotation_euler',frame=frame)
        result.append('        root.addOrReplaceChild("'+key+'", CubeListBuilder.create()')
        for cube in reversed(joint.children):
            u,v=cube['uv']
            pts=[(round(p.co.x*16),round(-p.co.z*16),round(p.co.y*16)) for p in cube.data.vertices]
            low=[min(col) for col in zip(*pts)]
            size=[max(col)-min(col) for col in zip(*pts)]
            numbers=', '.join(map(str,low+size))
            result.append(f'                .texOffs({u}, {v}).addBox({numbers})')
        x,z,y=joint.location
        result.append(f'                , PartPose.offset({round(x*16)}, {round(-y*16)}, {round(z*16)}));')
    result.extend(['        return LayerDefinition.create(mesh, 128, 128);','    }'])
    return '\n'.join(result)

bpy.ops.wm.read_factory_settings(use_empty=True)
methods=[build(i,key) for i,key in enumerate(NAMES)]
bpy.context.scene.frame_end=40
bpy.context.scene.frame_set(1)
bpy.context.preferences.filepaths.save_version=0
bpy.ops.wm.save_as_mainfile(filepath=str(HERE/'venus_wells.blend'))
bpy.ops.export_scene.gltf(filepath=str(HERE/'venus_wells.glb'),export_format='GLB',export_animations=True)
cases='\n'.join('            case '+key.upper()+' -> '+key+'();' for key in NAMES)
JAVA.write_text('''package cn.minerealms.ImmersiveAstra.venus;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;

// Baked from Blender mesh bounds and UV origins by art/venus_wells/build.py.
final class WellMeshes {
    private WellMeshes() {}

    static LayerDefinition layer(DeepVenus.Kind kind) {
        return switch (kind) {
'''+cases+'''
        };
    }

'''+ '\n\n'.join(methods).replace('\n                , PartPose',',\n                PartPose')+'\n}\n',encoding='utf8')
