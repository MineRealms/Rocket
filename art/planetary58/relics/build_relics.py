"""Original fantasy relic studies for IA. blender -b --factory-startup -t 2 --python build_relics.py"""
from pathlib import Path
import bpy, json
from math import pi, sin, cos
from mathutils import Vector
B = bpy
D = Path(__file__).resolve().parent
B.ops.wm.read_factory_settings(use_empty=True)
sc = B.context.scene
sc.world = B.data.worlds.new('Studio')
sc.world.color = (.23,.27,.4)

def mat(name, rgb, metal=.55, glow=0):
    m = B.data.materials.new(name)
    m.use_nodes = True
    m.diffuse_color = (*rgb,1)
    n = next(n for n in m.node_tree.nodes if n.type=='BSDF_PRINCIPLED')
    n.inputs['Base Color'].default_value = (*rgb,1)
    n.inputs['Metallic'].default_value = metal
    n.inputs['Roughness'].default_value = .34
    if glow:
        n.inputs['Emission Color'].default_value=(*rgb,1)
        n.inputs['Emission Strength'].default_value=glow
    return m

night=mat('Basalt',(.024,.045,.092))
slate=mat('Blued ridges',(.10,.18,.26))
ivory=mat('Fired alumina',(.77,.71,.58),.27)
gold=mat('Brushed electrum',(.85,.47,.135),.72)
rose=mat('Martian copper',(.62,.173,.063))
glass=mat('Mirror ice',(.25,.71,.89),.3)
aqua=mat('Moonlight',(.08,.82,1),.1,1.25)
ember=mat('Daylight',(1,.29,.025),.15,1.35)
iris=mat('Deep echo',(.59,.135,.98),.1,1.4)
green=mat('Luminous vein',(.12,1,.56),.12,1.2)
back=mat('Gallery',(.008,.015,.037),0)

def finish(name,pos,m,rot=(0,0,0)):
    o=B.context.object
    o.name=name
    o.location=pos
    o.rotation_euler=rot
    o.data.materials.append(m)
    return o

def block(pos,size,m,angle=0,edge=.018):
    B.ops.mesh.primitive_cube_add(size=1)
    o=B.context.object
    for v in o.data.vertices:
        for i in range(3): v.co[i]*=size[i]
    finish('Inlay',pos,m,(0,-angle,0))
    if edge:
        b=o.modifiers.new('Cut corners','BEVEL')
        b.width=min(edge,min(size)*.26)
        b.segments=1
    return o

def disc(x,y,z,r,d,m,n=12):
    B.ops.mesh.primitive_cylinder_add(vertices=n,radius=r,depth=d)
    return finish('Seal',(x,y,z),m,(pi/2,0,0))

def gem(x,y,z,r,h,m):
    B.ops.mesh.primitive_ico_sphere_add(subdivisions=1,radius=r)
    o=finish('Cut shard',(x,y,z),m)
    o.scale.z=h/r
    return o

def ring(x,y,z,r,w,m,n=28,frac=1,start=0):
    for i in range(round(n*frac)):
        a=start+(i+.5)*2*pi/n
        block((x+r*cos(a),y,z+r*sin(a)),(2*r*sin(pi/n)*.972,w*1.16,w),m,a+pi/2,.009)

def ticks(x,y,z,r,m,n=12):
    for i in range(n):
        a=2*pi*i/n
        block((x+r*cos(a),y,z+r*sin(a)),(.134 if i%3==0 else .075,.046,.041),m,a,.006)

def spine(z,length,metal):
    block((0,0,z),(.19,.24,length),night,edge=.04)
    for side in [-1,1]:
        block((side*.096,-.025,z),(.025,.18,length*.86),metal)
    for i in range(6):
        block((0,-.105,z+(i-2.5)*length*.113),(.185,.07,.06),slate,.14)
    for side in [-1,1]:
        block((0,0,z+side*length/2),(.29,.30,.115),metal)

def moon():
    spine(-.80,1.25,ivory)
    gem(0,0,-1.60,.136,.21,aqua)
    ring(0,0,.54,.88,.185,night,24,.83,-pi/3)
    ring(0,-.065,.54,.995,.079,ivory,24,.83,-pi/3)
    ring(0,-.19,.54,.845,.057,gold,24,.83,-pi/3)
    ring(0,.03,.54,.61,.066,glass,18,.67,.6)
    disc(0,0,.54,.34,.24,gold,8)
    disc(0,-.14,.54,.26,.13,night,8)
    gem(0,-.29,.54,.21,.30,aqua)
    for i in range(5):
        a=pi*(i+1)/5
        gem(1.17*cos(a),0,.54+1.17*sin(a),.064,.105,aqua)
    for i in range(9):
        a=pi*(i-.5)/9
        block((.9*cos(a),-.2,.54+.9*sin(a)),(.05,.034,.1),aqua,a)
    for s in [-1,1]:
        block((.24*s,0,-.25),(.52,.29,.12),gold,.37*s)
    disc(0,-.20,-.26,.14,.12,slate,8)
    disc(0,-.29,-.26,.071,.08,aqua,6)

def sun():
    disc(0,.05,0,1.19,.25,night,12)
    ring(0,-.105,0,1.15,.14,rose,12)
    ring(0,-.23,0,.95,.075,gold,24)
    ticks(0,-.27,0,.795,ivory,24)
    for i in range(8):
        a=i*pi/4
        block((1.29*cos(a),.03,1.29*sin(a)),(.56,.31,.39),rose,a+pi/4,.06)
        block((1.30*cos(a),-.15,1.30*sin(a)),(.31,.11,.29),gold,a+pi/4)
        block((1.30*cos(a),-.225,1.30*sin(a)),(.175,.07,.175),night,a+pi/4)
        block((1.30*cos(a),-.27,1.30*sin(a)),(.082,.047,.082),ember,a+pi/4)
        block((.545*cos(a),-.21,.545*sin(a)),(.18,.12,.105),rose,a)
    disc(0,-.32,0,.45,.21,slate,8)
    disc(0,-.445,0,.343,.12,gold,8)
    gem(0,-.58,0,.255,.36,ember)

def chime():
    for s in [-1,1]:
        block((.56*s,0,.95),(.94,.29,.18),slate,.30*s)
        block((.63*s,-.16,1.04),(.83,.1,.075),ivory,.30*s)
        block((.93*s,0,1.29),(.2,.25,.52),gold,-.27*s)
        gem(.98*s,0,1.59,.113,.155,green)
    ring(0,0,1.08,.47,.115,gold,12)
    disc(0,-.109,1.08,.23,.18,slate,6)
    gem(0,-.26,1.08,.14,.19,green)
    for i in range(-2,3):
        x=i*.395
        bottom=-1.44+abs(i)*.33
        top=.55+.076*abs(i)
        length=top-bottom
        block((x,0,top+.18),(.038,.052,.45),gold)
        block((x,0,(top+bottom)/2),(.224,.245,length),night,edge=.045)
        block((x,-.135,(top+bottom)/2),(.125,.072,length*.83),ivory)
        block((x,-.177,bottom+.48),(.052,.028,.46),green)
        for z in [top-.04,bottom+.02]:
            block((x,-.01,z),(.277,.267,.105),gold)
        gem(x,0,bottom-.19,.118,.165,green)

def codex():
    for s in [-1,1]:
        a=.105*s
        x=s*.696
        block((x,.14,0),(1.33,.34,2.06),night,a,.073)
        block((x,-.08,0),(1.19,.19,1.87),gold,a,.034)
        block((x,-.2,0),(1.10,.096,1.78),slate,a)
        for j in range(7):
            z=(j-3)*.194
            block((x-z*a,-.266,z),(.81 if j%3 else .61,.045,.029),iris if j%3==0 else ivory,a,.006)
        for t in [-1,1]:
            block((x+s*.5-t*a,-.176,t*.87),(.326,.274,.32),rose,pi/4)
            disc(x+s*.5-t*a,-.35,t*.87,.084,.091,gold,8)
    block((0,-.255,0),(.168,.22,2.31),gold)
    for t in [-1,1]:
        gem(0,-.286,t*1.35,.128,.208,iris)
    ring(0,-.46,0,.622,.083,gold,12)
    for i in range(4):
        a=i*pi/2
        block((.616*cos(a),-.5,.616*sin(a)),(.178,.16,.178),iris,pi/4)
    gem(0,-.56,0,.327,.46,iris)

info={}
for name,build,x,z in [('lunar_astrolabe',moon,-2.12,1.98),('solar_aegis',sun,2.12,1.98),
                       ('rift_chimes',chime,-2.12,-1.98),('ink_codex',codex,2.12,-1.98)]:
    before=set(B.data.objects)
    build()
    pieces=sorted(set(B.data.objects)-before,key=lambda x:x.name)
    B.ops.object.select_all(action='DESELECT')
    for o in pieces: o.select_set(True)
    B.context.view_layer.objects.active=pieces[0]
    B.ops.object.convert(target='MESH')
    B.ops.object.join()
    o=B.context.object
    B.ops.object.transform_apply(location=False,rotation=True,scale=True)
    B.ops.object.origin_set(type='ORIGIN_CURSOR')
    o.name=name
    o.data.calc_loop_triangles()
    info[name]={'solids':len(pieces),'triangles':len(o.data.loop_triangles)}
    B.ops.export_scene.gltf(filepath=str(D/(name+'.glb')),export_format='GLB',use_selection=True)
    o.location=(x,0,z)
    o.rotation_euler=(0,0,.29 if x<0 else -.24)
(D/'manifest.json').write_text(json.dumps(info,indent=2)+'\n')
block((0,1.0,0),(30,.12,25),back,edge=0)
for x,z in [(-2.12,1.98),(2.12,1.98),(-2.12,-1.98),(2.12,-1.98)]:
    disc(x,.89,z,1.876,.036,night,40)
    ring(x,.845,z,1.803,.015,slate,48)
    ticks(x,.81,z,1.775,slate,24)
def aim(o):
    o.rotation_euler=(-o.location).to_track_quat('-Z','Y').to_euler()
for loc,power,color,size in [((-4,-6,7),770,(1,.88,.69),5),((6,-4,3),480,(.71,.89,1),4),((0,-4,-5),290,(.56,.72,1),4)]:
    B.ops.object.light_add(type='AREA',location=loc)
    o=B.context.object
    o.data.energy=power
    o.data.color=color
    o.data.size=size
    aim(o)
B.ops.object.camera_add(location=(0,-21,2))
sc.camera=B.context.object
aim(sc.camera)
sc.camera.data.type='ORTHO'
sc.camera.data.ortho_scale=8.7
sc.render.engine='CYCLES'
sc.cycles.samples=6
sc.cycles.use_denoising=True
sc.render.resolution_x=1180
sc.render.resolution_y=1110
sc.render.resolution_percentage=100
sc.render.filepath=str(D/'relics.png')
B.ops.render.render(write_still=True)
