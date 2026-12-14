"""Shared meter-space mesh, UV and labPBR export for the two orbital fleets."""
import bpy
from pathlib import Path
from math import pi, sin, cos
from mathutils import Vector, Matrix
from collections import defaultdict

ROOT = Path(__file__).resolve().parents[2]
OUT = None
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
bpy.context.preferences.filepaths.save_version = 0
# Material order also addresses the LabPBR palette. Slots 12+ are light sources.
STANDARD = [
    ('carbon','262d32',.29,.54), ('tungsten','586269',.82,.45), ('nickel','a3acb1',.84,.34),
    ('ceramic','e1e5e5',.13,.44), ('oxide','b0b8ba',.44,.42), ('hazard','dfe3e2',.19,.44),
    ('gold','8c9292',.77,.27), ('cobalt','7a858e',.52,.42), ('teal','89959a',.45,.42),
    ('porcelain','cdd4d6',.28,.4), ('window','263d48',.16,.14), ('solar','273f55',.4,.25),
    ('porthole','a9ccdb',.23,.19), ('strip','effaff',.21,.25), ('beacon','ff902e',.08,.32),
    ('plasma','8eccff',.1,.2), ('ion','dcfcff',.1,.2)]
TILE=128
def linear(c):
    return [((int(c[k:k+2],16)/255+.055)/1.055)**2.4 for k in (0,2,4)]
palette = []
def initialize(out,materials=STANDARD):
    global OUT,paints
    paints=materials
    OUT=out
    OUT.mkdir(exist_ok=True, parents=True)
    palette.clear()
    for i,(name,color,metal,rough) in enumerate(paints):
        mat = bpy.data.materials.new(f'y{i:02}_{name}')
        mat.use_nodes = True
        bs = next(n for n in mat.node_tree.nodes if n.type=='BSDF_PRINCIPLED')
        mat.diffuse_color = bs.inputs['Base Color'].default_value = (*linear(color),1)
        bs.inputs['Metallic'].default_value = metal
        bs.inputs['Roughness'].default_value = rough
        if i>=12:
            bs.inputs['Emission Color'].default_value = mat.diffuse_color
            bs.inputs['Emission Strength'].default_value = 2 if i==12 else 5
        palette.append(mat)

    png('enamel',albedo)
    png('enamel_s',spec)
    png('enamel_n',normal)
# Write a deterministic high-resolution palette and its labPBR maps without requiring Pillow in Blender.
import struct, zlib
def png(name, pixel):
    def chunk(k,b):
        return struct.pack('>I',len(b))+k+b+struct.pack('>I',zlib.crc32(k+b))
    raw = b''.join(b'\0'+b''.join(bytes(pixel(x,y)) for x in range(32*TILE)) for y in range(TILE))
    (OUT/(name+'.png')).write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',32*TILE,TILE,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b''))
def grain(x,y):
    # Linear machining marks in the brushed alloys, finer isotropic enamel.
    i=x//TILE
    if i>=10: return 0
    def rand(a,b):
        h=(a*374761393+b*668265263+i*69069)&0xffffffff
        return (((h^(h>>13))*1274126177)>>16 & 255)/127.5-1
    if i in (0,1,2,6): return 2.4*rand(x//9,y)+1.45*rand(x,y)
    return (1.65 if i==3 else 2.2)*rand(x,y)+.8*rand(x//7,y//7)
def albedo(x,y):
    color=bytes.fromhex(paints[x//TILE%len(paints)][1])
    return (*[min(255,max(0,round(c+grain(x,y)))) for c in color],255)
def spec(x,y):
    i=x//TILE
    n,c,m,r = paints[i%len(paints)]
    return (round((1-r)*255+grain(x,y)*1.3), 230 if m>.6 else 10, 0, 164 if i==12 else 247 if 13<=i<=16 else 0)
def normal(x,y):
    # High B = unoccluded. A=255 is the flat reference plane for parallax.
    a=grain(x,y)
    return (128+round(.82*(a-grain(x+1,y))),128+round(.82*(a-grain(x,y+1))),255,255)
parts = {}
def begin(key):
    global name,geometry
    name,geometry = key,defaultdict(lambda:([],[]))
def solid(m,vs,fs):
    v,f=geometry[m]
    base=len(v)
    v.extend(vs)
    f.extend([tuple(i+base for i in face) for face in fs])
def bridge(m,a,b,cap=True):
    k=len(a)
    faces=[(i,(i+1)%k,k+(i+1)%k,k+i) for i in range(k)]
    if cap: faces.extend([tuple(reversed(range(k))),tuple(range(k,k*2))])
    solid(m,a+b,faces)
def cube(m,p,d,ch=0):
    x,y,z=p; w,l,h=(v/2 for v in d)
    t=min(w*.85,l*.85,ch)
    xy=[(-w+t,-l),(w-t,-l),(w,-l+t),(w,l-t),(w-t,l),(-w+t,l),(-w,l-t),(-w,-l+t)] if ch else [(-w,-l),(w,-l),(w,l),(-w,l)]
    bridge(m,*[[(x+a,y+b,z+i*h) for a,b in xy] for i in (-1,1)])
def bar(m,a,b,r,r2=None,n=8,cap=True):
    u,v=Vector(a),Vector(b)
    rot=(v-u).to_track_quat('Z','Y')
    ring=[rot@Vector((cos(pi*(2*i+1)/n),sin(pi*(2*i+1)/n),0)) for i in range(n)]
    bridge(m,[u+p*r for p in ring],[v+p*(r if r2==None else r2) for p in ring],cap)
def axial(m,a,b,r,s=None,x=0,z=0,n=12):
    bar(m,(x,a,z),(x,b,z),r,s,n)
def shape(m,rows):
    rings=[]
    for y,x,h,z in rows:
        rings.append([(x*a,y,z+h*b) for a,b in [(-.74,-1),(-1,-.56),(-1,.45),(-.68,1),(.68,1),(1,.45),(1,-.56),(.74,-1)]])
    for a,b in zip(rings,rings[1:]): bridge(m,a,b,False)
    solid(m,rings[0]+rings[-1],[tuple(reversed(range(8))),tuple(range(8,16))])
def finish():
    collection=bpy.data.collections.new(name)
    scene.collection.children.link(collection)
    bpy.ops.object.select_all(action='DESELECT')
    for m,(v,f) in sorted(geometry.items()):
        mesh=bpy.data.meshes.new(name+'_'+paints[m][0])
        mesh.from_pydata(v,[],f)
        mesh.materials.append(palette[m])
        mesh.update()
        # Keep UVs inside their own tile even on the bevels. The game adds the slot offset.
        uv=mesh.uv_layers.new(name='Surface')
        for face in mesh.polygons:
            loops=list(face.loop_indices)
            points=[mesh.vertices[mesh.loops[j].vertex_index].co for j in loops]
            axes=sorted(range(3),key=lambda k:max(pt[k] for pt in points)-min(pt[k] for pt in points),reverse=True)
            for axis,k in enumerate(axes[:2]):
                lo=min(pt[k] for pt in points)
                span=max(pt[k] for pt in points)-lo
                for j,pt in zip(loops,points):
                    uv.data[j].uv[axis]=.04+.92*(pt[k]-lo)/max(span,.67)
        obj=bpy.data.objects.new(mesh.name,mesh)
        collection.objects.link(obj)
        obj.select_set(True)
        bpy.context.view_layer.objects.active=obj
    bpy.ops.export_scene.gltf(filepath=str(OUT/(name+'.glb')),export_format='GLB',use_selection=True,
        export_yup=True,export_cameras=False,export_animations=False,export_extras=False)
    parts[name]=collection
    collection.hide_render=True
    collection.hide_viewport=True

def bell(x,z,r,y):
    for a,b,ra,rb,m in [(0,.5,1,.69,1),(.12,.19,.97,.94,2),(.49,.61,.71,.71,6),(.6,.86,.79,.82,0)]:
        axial(m,y+a*r,y+b*r,ra*r,rb*r,x,z)
    axial(0,y-.01,y+.01,r*.82,None,x,z)
    axial(15,y-.022,y-.015,r*.45,None,x,z)
def instance(key,p=(0,0,0),spin=0,angle=0,scale=(1,1,1)):
    for obj in parts[key].objects:
        o=obj.copy()
        scene.collection.objects.link(o)
        o.matrix_world=Matrix.Translation(p)@Matrix.Rotation(spin,4,'Z')@Matrix.Rotation(angle,4,'Y')@Matrix.Diagonal((*scale,1))

def apply_atlas():
    surface=bpy.data.images.load(str(OUT/'enamel.png'))
    surface.pack()
    for m,mat in enumerate(palette):
        tree=mat.node_tree
        bs=next(node for node in tree.nodes if node.type=='BSDF_PRINCIPLED')
        tex=tree.nodes.new('ShaderNodeTexImage')
        tex.image=surface
        tex.interpolation='Closest'
        coords=tree.nodes.new('ShaderNodeTexCoord')
        transform=tree.nodes.new('ShaderNodeMapping')
        transform.inputs['Scale'].default_value=(1/32,1,1)
        transform.inputs['Location'].default_value=(m/32,0,0)
        tree.links.new(coords.outputs['UV'],transform.inputs['Vector'])
        tree.links.new(transform.outputs['Vector'],tex.inputs['Vector'])
        tree.links.new(tex.outputs['Color'],bs.inputs['Base Color'])
