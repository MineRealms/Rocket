"""IA warp generator. Author the game mesh and optionally inspect it in Blender.
python tools/warp_model.py
blender -b --factory-startup -P tools/warp_model.py -- path/to/preview.png
"""
import math as m, json, sys
from pathlib import Path
root=Path(__file__).resolve().parents[1]/'common/src/main/resources/assets/immersiveastra'
parts={}
def box(mat,x,y,z,w,h,d,angle=0,slope=0):
    parts.setdefault(group,[]).append([mat,*[round(v,4) for v in (x,y,z,w,h,d,angle,slope)]])
def hoop(r,y,w,h,n,mat,gap=.03,shift=0):
    for i in range(n):
        a=(i+shift)*360/n
        box(mat,0,y,r,2*r*m.tan(m.pi/n)-gap,h,w,a)
group="stator"
for a in (0,90,180,270):
    for x in (-8,8):
        box(1,x,1.27,12.92,1.23,.47,6.16,a)
        box(0,x,1.18,14.97,2.12,.32,1.72,a)
        for off in (-.34,.34):
            box(2,x+off,1.61,12.82,.21,.21,5.85,a)
            box(1,x+off,1.61,15.67,.34,.34,.26,a)
        for z in (10.42,12.39,13.72,15.22):
            box(0,x,1.68,z,1.37,.21,.28,a)
        box(1,x,1.36,4.18,.79,.48,3.72,a)
        box(2,x,1.65,4.18,.39,.2,3.72,a)
        box(0,x,1.33,2.38,1.14,.65,.87,a)
        box(1,x/2,1.36,2.38,abs(x)-.78,.48,.79,a)
        box(0,x/2,1.64,2.38,abs(x)-.8,.17,.52,a)

for a in (45,135,225,315):
    r=8*2**.5
    box(1,0,4.35,r,3.3,.7,3.3,a)
    box(0,0,4.85,r,3,.35,3,a)
    box(1,0,9,r,1.6,8.1,1.5,a)
    for x in (-1.08,1.08):
        box(0,x,7.62,r,.59,5.4,1.36,a)
        box(1,x,7.62,r+.74,.34,4.75,.18,a)
        box(3,x,7.62,r+.84,.12,3.45,.04,a)
        box(2,x,8.2,r-1,.27,6.85,.31,a)
        box(1,x,6.64,r-2.37,.31,4.3,.34,a,47)
        box(0,x,5.19,r-3.96,.52,.55,.64,a)
    for y in (5.2,6.1,8.85,9.75):
        box(1,0,y,r,2.95,.19,2.18,a)
    for t in range(9):
        box(2,0,6.55+.24*t,r,.93,.15,2.19,a)
    box(1,0,11.5,r,3.8,1.85,2.8,a)
    for x in (-1.55,1.55):
        box(0,x,12.13,r,.62,2.25,2.96,a)
        box(2,x,12.75,r,.75,.21,3.13,a)
    box(0,0,12.52,r,2.4,.24,2.73,a)
    for x in (-.86,.86):
        box(1,x,13.34,r,.66,1.42,1.7,a)
        box(0,x,14.23,r,.54,1.15,1.05,a)
        box(3,x,14.9,r,.5,.23,.99,a)
        box(1,x,15.47,r,.15,.94,.23,a)
    box(1,0,5.1,r-3.8,2.8,.7,5,a)
    box(0,0,5.51,r-3.8,1.23,.19,5,a)
    for x in (-.96,.96):
        box(2,x,5.58,r-3.8,.29,.26,5,a)
for r,y,w,h,n,mat in [(11.3,10.62,1.36,.39,32,1),(11.3,11.63,1.36,.39,32,1),
                       (11.3,11.14,1.11,.68,32,2),(10.68,11.13,.1,.27,32,3),
                       (7.3,5.07,.93,.69,24,0),(7.3,5.49,.52,.2,24,1),
                       (2.1,2.58,.85,.9,16,1),(2.16,3.16,.61,.25,16,2),
                       (2.2,3.51,.83,.42,16,0),(1.54,3.47,.24,.45,16,3)]:
    hoop(r,y,w,h,n,mat,shift=.5)
for i in range(32):
    if i%8==4: continue
    a=i*360/32
    box(0,0,11.11,11.98,.63,1.59,.4,a)
    box(1,0,11.11,12.2,.41,.83,.09,a)
    box(3,0,11.11,12.26,.19,.59,.04,a)
for i in range(8):
    a=i*45
    box(1,0,3.75,4.25,1.06,.5,3.98,a,26)
    box(0,0,4.07,4.25,.72,.18,3.98,a,26)
    box(2,0,4.53,6.28,1.35,.57,1.02,a)
    box(1,0,5.07,6.11,1.25,.5,1.35,a)
group="rotor"
for r,y,w,h,n,mat in [(6.45,7.93,1.08,.74,24,1),(6.52,8.42,1.13,.28,24,0),
                       (6.52,7.41,1.13,.28,24,0),(5.8,7.93,.26,.34,24,3),
                       (3.23,9.39,.92,.43,16,1),(3.3,9.73,.82,.23,16,2)]:
    hoop(r,y,w,h,n,mat,shift=.5)
for a in range(0,360,45):
    box(1,0,8.87,4.83,1.2,.38,3.6,a,-23)
    box(0,0,9.13,4.83,.94,.18,3.6,a,-23)
    box(2,0,7.95,7.16,1.07,1.36,.48,a)
    box(3,0,9.42,2.69,.56,.47,.25,a)
    for x in (-.68,.68):box(0,x,7.96,6.62,.25,1.51,1.6,a)
group="iris"
for r,y,w,h,n,mat in [(4.6,13.79,1.13,.73,24,0),(4.64,13.13,.8,.38,24,1),
                      (4.3,14.35,.49,.33,24,2),(3.97,13.7,.27,.48,24,3)]:
    hoop(r,y,w,h,n,mat,shift=.5)
for i in range(12):
    a=i*30
    box(1,0,13.9,4.7,.68,1.82,1.45,a)
    box(0,0,15.04,4.41,.58,1.1,1.22,a,25)
    box(3,0,15.62,4.14,.46,.16,1.01,a,25)
    box(2,0,13.7,5.5,.43,.68,.26,a)
    box(1,0,13.11,5.95,.3,.3,1.39,a)
path=root/'spacecraft/warp/assembly.json'
path.parent.mkdir(exist_ok=True,parents=True)
path.write_text(json.dumps(parts,separators=(',',':')).replace('],[','],\n[')+'\n')
if '--' not in sys.argv:sys.exit(0)
import bpy
from mathutils import Matrix, Vector
bpy.ops.wm.read_factory_settings(use_empty=True)
scene=bpy.context.scene
scene.render.engine='CYCLES'
scene.cycles.samples=10
scene.cycles.use_denoising=True
scene.render.resolution_x=1160
scene.render.resolution_y=970
scene.render.resolution_percentage=100
scene.world=bpy.data.worlds.new('Orbit')
scene.world.use_nodes=True
scene.world.node_tree.nodes.get('Background').inputs['Color'].default_value=(.004,.011,.028,1)
materials=[]
for k in ['porcelain','basalt','inductor','plasma','warp_pillar','warp_node','warp_cooler','warp_coil','beam']:
    mat=bpy.data.materials.new(k)
    mat.use_nodes=True
    nodes=mat.node_tree.nodes
    bs=nodes.get("Principled BSDF")
    if k!='beam':
        image=nodes.new("ShaderNodeTexImage")
        image.image=bpy.data.images.load(str(root/'textures'/('block' if k.startswith('warp') else 'entity/warp')/(k+'.png')))
        image.interpolation='Closest'
        mat.node_tree.links.new(image.outputs[0],bs.inputs['Base Color'])
    bs.inputs['Metallic'].default_value=.54
    bs.inputs['Roughness'].default_value=.38
    if k in ('plasma','beam'):
        bs.inputs['Emission Color'].default_value=(.18,.87,1,1)
        bs.inputs['Emission Strength'].default_value=4 if k=='plasma' else 15
    materials.append(mat)
def draw(label,boxes):
    verts,faces,indices=[],[],[]
    for mat,x,y,z,w,h,d,angle,slope in boxes:
        mat4=Matrix.Rotation(m.radians(angle),4,'Z') @ Matrix.Translation((x,z,y)) @ Matrix.Rotation(m.radians(slope),4,'X')
        k=len(verts)
        for c in range(8):
            verts.append(mat4@Vector((w*(int(bool(c&1))-.5),d*(int(bool(c&2))-.5),h*(int(bool(c&4))-.5))))
        for f in [(0,2,3,1),(4,5,7,6),(0,1,5,4),(2,6,7,3),(1,3,7,5),(0,4,6,2)]:
            faces.append(tuple(k+i for i in f))
            indices.append(mat)
    mesh=bpy.data.meshes.new(label)
    mesh.from_pydata(verts,[],faces)
    obj=bpy.data.objects.new(label,mesh)
    scene.collection.objects.link(obj)
    for mat in materials:mesh.materials.append(mat)
    uv=mesh.uv_layers.new()
    for poly,i in zip(mesh.polygons,indices):
        poly.material_index=i
        for v,coord in zip(poly.loop_indices,[(0,0),(1,0),(1,1),(0,1)]):uv.data[v].uv=coord
    return obj
for label,boxes in parts.items():draw(label,boxes)
base=[]
for x in range(32):
    for z in range(32):
        a,b=min(x,31-x),min(z,31-z)
        tower=6<=a<=9 and 6<=b<=9
        hub=min(a,b)>=14
        shaft=tower and 7<=a<=8 and 7<=b<=8
        if min(a,b)<=1 or tower or hub or max(a,b)==15:
            base.append([1 if min(a,b)!=0 else 0,x-15.5,.5,z-15.5,.99,1,.99,0,0])
        if tower or hub:base.append([6 if shaft else 5 if min(a,b)==15 else 7,x-15.5,1.5,z-15.5,.99,1,.99,0,0])
        if shaft:
            for y in (2.5,3.5):base.append([4,x-15.5,y,z-15.5,.99,1,.99,0,0])
draw("GT footprint proxy",base)
draw("Column",[[8,0,22,0,1.62,40,1.62,a,0] for a in [0,45]])
for power,rot,color in [(5,(.4,-.6,.35),(1,.95,.87)),(3,(-1.3,.5,.6),(.6,.83,1)),(2,(.8,1.6,.25),(.56,.71,1))]:
    bpy.ops.object.light_add(type='SUN',rotation=rot)
    light=bpy.context.object.data
    light.energy=power
    light.angle=.17
    light.color=color
bpy.ops.object.camera_add(location=(35,-52,39))
camera=scene.camera=bpy.context.object
camera.rotation_euler=(Vector((0,0,6.4))-camera.location).to_track_quat('-Z','Y').to_euler()
camera.data.type='ORTHO'
camera.data.ortho_scale=46
scene.use_nodes=True
tree=scene.compositing_node_group=bpy.data.node_groups.new('Bloom','CompositorNodeTree')
tree.interface.new_socket(name='Image', in_out='OUTPUT',socket_type='NodeSocketColor')
out=tree.nodes.new('NodeGroupOutput')
source=tree.nodes.new('CompositorNodeRLayers')
glow=tree.nodes.new('CompositorNodeGlare')
if 'Type' in glow.inputs:glow.inputs['Type'].default_value='Fog Glow'
tree.links.new(source.outputs[0],glow.inputs[0])
tree.links.new(glow.outputs[0],out.inputs[0])
scene.render.filepath=sys.argv[sys.argv.index('--')+1]
bpy.ops.wm.save_as_mainfile(filepath=str(Path(scene.render.filepath).with_suffix('.blend')))
bpy.ops.render.render(write_still=True)
