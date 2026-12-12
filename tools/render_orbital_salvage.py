"""Run with blender -b -t 3 --factory-startup --python tools/render_orbital_salvage.py.
Extract the actual block plan with the JDK. Does not load or alter an existing .blend.
"""
import math
import sys
import subprocess
from pathlib import Path
import bpy
from mathutils import Vector

repo = Path(__file__).resolve().parents[1]
source = repo / 'forge-1.20.1-47.4.29-mdk/src/main'
cache = repo / '.local-cache/p1/orbit'
out = repo / 'docs/validation/frontier-p1'
cache.mkdir(parents=True, exist_ok=True)
out.mkdir(parents=True, exist_ok=True)
textures = source / 'resources/assets/immersiveastra/textures'
code = (source / 'java/cn/minerealms/ImmersiveAstra/frontier/orbit/DerelictStation.java').read_text(encoding='utf8')
plan = code[code.index('static final BlockPos PORT'):code.index('private static boolean clear')]
java = cache / 'DerelictStation.java'
java.write_text("""
import java.util.*;
class DerelictStation {
    record BlockPos(int x,int y,int z) {
        BlockPos offset(BlockPos p){return offset(p.x,p.y,p.z);}
        BlockPos offset(int i,int j,int k){return new BlockPos(x+i,y+j,z+k);}
    }
    enum Block { HULL,TREAD,RELAY,ARRAY; Block get(){return this;} }
    static final Block HULL=Block.HULL,TREAD=Block.TREAD,RELAY=Block.RELAY,ARRAY=Block.ARRAY;
""" + plan + """
    public static void main(String[] args){
        plan(new BlockPos(0,0,0)).forEach((p,b)->System.out.println(p.x+" "+p.y+" "+p.z+" "+b));
    }
}
""", encoding='utf8')
cells = {}
for line in subprocess.check_output(['java', str(java)], text=True).splitlines():
    x,y,z,b = line.split()
    cells[int(x),int(y),int(z)] = b
print('Derelict station plan', len(cells), 'blocks')

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.engine = 'CYCLES'
scene.cycles.samples = 6
scene.cycles.max_bounces = 2
scene.cycles.use_denoising = True
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = 'PNG'
scene.view_settings.view_transform = 'AgX'
scene.view_settings.look = 'AgX - Medium High Contrast'
scene.world = bpy.data.worlds.new('Orbit')
scene.world.use_nodes = True
nodes = scene.world.node_tree.nodes
bg = nodes['Background']
bg.inputs['Color'].default_value = (.024,.041,.09,1)
bg.inputs['Strength'].default_value = .5

def light(power, color, angles):
    lamp = bpy.data.lights.new('Sun','SUN')
    lamp.energy = power
    lamp.color = color
    lamp.angle = .2
    obj = bpy.data.objects.new('Sun',lamp)
    scene.collection.objects.link(obj)
    obj.rotation_euler = [math.radians(v) for v in angles]

light(4.3,(1,.79,.61),(33,20,-24))
light(2.8,(.39,.65,1),(-47,-43,-70))
light(1.7,(.4,.74,1),(65,-33,28))
camera = bpy.data.cameras.new('Survey')
cam = bpy.data.objects.new('Survey',camera)
scene.collection.objects.link(cam)
scene.camera = cam
camera.type = 'ORTHO'
def aim(target,view,scale,w,h):
    cam.location = Vector(target)+Vector(view)
    cam.rotation_euler = (-Vector(view)).to_track_quat('-Z','Y').to_euler()
    camera.ortho_scale = scale
    scene.render.resolution_x,scene.render.resolution_y = w,h

def material(texture,emit=0):
    mat = bpy.data.materials.new(texture)
    mat.use_nodes = True
    tree = mat.node_tree
    shader = tree.nodes['Principled BSDF']
    tex = tree.nodes.new('ShaderNodeTexImage')
    tex.image = bpy.data.images.load(str(textures/(texture+'.png')))
    tex.interpolation = 'Closest'
    tree.links.new(tex.outputs['Color'],shader.inputs['Base Color'])
    shader.inputs['Roughness'].default_value = .77
    if emit:
        tree.links.new(tex.outputs['Color'],shader.inputs['Emission Color'])
        shader.inputs['Emission Strength'].default_value = emit
    return mat

faces = []
verts = []
uvs = []
indices = []
def quad(points,idx,uv=(0,0,1,1)):
    n = len(verts)
    verts.extend(points)
    faces.append((n,n+1,n+2,n+3))
    indices.append(idx)
    u,v,w,h = uv
    uvs.extend([(u,1-v-h),(u+w,1-v-h),(u+w,1-v),(u,1-v)])
def finish(name,mats):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts,[],faces)
    layer = mesh.uv_layers.new()
    for i,uv in enumerate(uvs):
        layer.data[i].uv = uv
    for mat in mats:
        mesh.materials.append(mat)
    for p,index in zip(mesh.polygons,indices):
        p.material_index = index
    obj = bpy.data.objects.new(name,mesh)
    scene.collection.objects.link(obj)
    faces.clear()
    verts.clear()
    indices.clear()
    uvs.clear()
    return obj

# Blender axes are east, north, up.
names = ['HULL','TREAD','RELAY','ARRAY']
directions = [((0,0,-1),(0,1,5,4)),((1,0,0),(1,2,6,5)),((0,0,1),(2,3,7,6)),((-1,0,0),(3,0,4,7)),((0,1,0),(4,5,6,7)),((0,-1,0),(3,2,1,0))]
for (x,y,z),name in cells.items():
    corners = [(x+dx,-z+dz,y+dy) for dy in (0,1) for dx,dz in ((0,0),(1,0),(1,1),(0,1))]
    for (dx,dy,dz),order in directions:
        if (x+dx,y+dy,z-dz) not in cells:
            quad([corners[k] for k in order], names.index(name))
station = finish('Drift', [material('block/drift_'+name,emit)
    for name,emit in [('hull',0),('walkway',.32),('relay',.65),('array',.06)]])
aim((8.5,-16,2),(23,60,55),45,1560,1040)
if "--jelly-only" not in sys.argv:
    scene.render.filepath = str(out/'derelict.png')
    bpy.ops.render.render(write_still=True)

# Sample CoronaRenderer.Body at age 0, including the articulated tentacles.
from mathutils import Matrix
station.hide_render = True
def cube(u,v,x,y,z,w,h,d,transform):
    points = []
    for yy in (y,y+h):
        for xx,zz in ((x,z),(x+w,z),(x+w,z+d),(x,z+d)):
            a,b,c = transform @ Vector((xx,yy,zz))
            points.append((a,c,-b))
    for order,i,j,a,b in [
        ((4,5,1,0),u+d,v+d,w,h),
        ((5,6,2,1),u+d+w,v+d,d,h),
        ((6,7,3,2),u+d+w+d,v+d,w,h),
        ((7,4,0,3),u,v+d,d,h),
        ((0,1,2,3),u+d+w,v,w,d),
        ((4,7,6,5),u+d,v,w,d),
    ]:
        quad([points[i] for i in order],0,(i/64,j/64,a/64,b/64))

bell = Matrix.Identity(4)
cube(0,0,-7,-5,-7,14,7,14,bell)
cube(0,22,-5,-8,-5,10,3,10,bell)
cube(0,36,-8,2,-8,16,2,16,bell)
cube(40,22,-3,4,-3,6,6,6,bell)
for i in range(8):
    angle = i*math.pi/4
    arm = Matrix.Translation((6*math.sin(angle),4,6*math.cos(angle))) @ Matrix.Rotation(angle,4,'Y') @ Matrix.Rotation(.3+.22*math.sin(angle),4,'X')
    tip = arm @ Matrix.Translation((0,6,0)) @ Matrix.Rotation(.38*math.sin(angle-1.1),4,'X')
    cube(0,55,-1,0,-1,2,6,2,arm)
    cube(10,55,-.5,0,-.5,1,5,1,tip)
    cube(16,55,-1,5,-1,2,2,2,tip)
jelly = finish('Corona jelly',[material('entity/corona_jelly',.25)])
aim((0,0,-4.5),(28,-49,16),36,920,920)
scene.render.filepath = str(out/'corona_jelly.png')
bpy.ops.render.render(write_still=True)
