"""Blender 5.2. Run with blender -b -t 5 -P concept.py -- hero interface cutaway"""
import bpy, os, sys, math, random
from mathutils import Vector,Quaternion
from pathlib import Path
from math import sin,cos,pi
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE))
from layout import hull,port,RCS
OUT=HERE.parents[1]/'docs/images/vessel-dock'
OUT.mkdir(exist_ok=True,parents=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
sc=bpy.context.scene
sc.name="IA  /  IV   ·   berth 01"
sc.render.engine='CYCLES'
sc.render.resolution_x=1600
sc.render.resolution_y=1040
sc.render.resolution_percentage=100
sc.render.image_settings.file_format='PNG'
sc.render.image_settings.color_mode='RGB'
sc.render.fps=24
sc.frame_start=1;sc.frame_end=168
sc.cycles.samples=18
sc.cycles.use_denoising=True
sc.cycles.max_bounces=5
sc.cycles.transparent_max_bounces=8
sc.cycles.use_adaptive_sampling=True
sc.cycles.adaptive_threshold=.08
sc.cycles.sample_clamp_indirect=3
sc.render.use_persistent_data=True
try:
    prefs=bpy.context.preferences.addons['cycles'].preferences
    prefs.compute_device_type='OPTIX'
    prefs.get_devices()
    for dev in prefs.devices:dev.use=(dev.type=='OPTIX')
    if any(d.use for d in prefs.devices):sc.cycles.device='GPU'
except Exception as e:print('Use CPU',e)
sc.view_settings.view_transform='AgX'
try:sc.view_settings.look='AgX - Medium High Contrast'
except:pass
sc.world=bpy.data.worlds.new('Studio')
sc.world.color=(.105,.138,.195)
sc.view_settings.exposure=.55
sc.unit_settings.system='METRIC'
bpy.context.preferences.filepaths.save_version=0
random.seed(131)
def col(name):
    c=bpy.data.collections.new(name);sc.collection.children.link(c);return c
C=col('00 _ Datum and rig')
def v(p):
    x,y,z=p
    return Vector((x,-z,y))
def link(o,parent=None):
    C.objects.link(o)
    o.parent=parent
    return o
def pivot(name,parent=None):
    o=link(bpy.data.objects.new(name,None),parent);o.empty_display_size=.25
    return o
ship=pivot('Ship   |   +Z forward    Y up    1 m grid')
dock=pivot('Port   |   hardpoint Z -7.50')
P=ship
def key(o,fr,delta):
    o.location=v(delta);o.keyframe_insert(data_path='location',frame=fr)
for t,d in [(1,7),(20,5.5),(58,1.2),(86,.20),(102,0),(168,0)]:key(ship,t,(0,0,d))
def mat(name,c,m=0,r=.42,e=0,tex=False,glass=False):
    a=bpy.data.materials.new(name);a.use_nodes=True;a.diffuse_color=(*c,1)
    nt=a.node_tree;n=nt.nodes;L=nt.links
    s=next(i for i in n if i.type=='BSDF_PRINCIPLED')
    s.inputs['Base Color'].default_value=(*c,1)
    s.inputs['Roughness'].default_value=r;s.inputs['Metallic'].default_value=m
    if e:
        s.inputs['Emission Color'].default_value=(*c,1)
        s.inputs['Emission Strength'].default_value=e
    if tex:
        noise=n.new('ShaderNodeTexNoise');noise.location=(-650,120)
        noise.inputs['Scale'].default_value=62;noise.inputs['Detail'].default_value=2.4
        xyz=n.new('ShaderNodeTexCoord');xyz.location=(-900,120);L.new(xyz.outputs['Object'],noise.inputs['Vector'])
        bump=n.new('ShaderNodeBump');bump.location=(-280,80);bump.inputs['Strength'].default_value=.14;bump.inputs['Distance'].default_value=.009
        L.new(noise.outputs['Fac'],bump.inputs['Height']);L.new(bump.outputs['Normal'],s.inputs['Normal'])
    if glass:
        t=n.new('ShaderNodeBsdfTransparent');t.inputs[0].default_value=(.58,.85,1,1)
        mix=n.new('ShaderNodeMixShader');mix.inputs[0].default_value=.69
        output=next(i for i in n if i.type=='OUTPUT_MATERIAL')
        L.new(s.outputs[0],mix.inputs[1]);L.new(t.outputs[0],mix.inputs[2]);L.new(mix.outputs[0],output.inputs[0])
    return a
white=mat('White ceramic · IV',(.71,.77,.81),.26,.34,tex=True)
bright=mat('Bright enamel',(.86,.89,.90),.17,.28)
pearl=mat('Silver ceramic',(.47,.56,.64),.36,.37,tex=True)
edge=mat('Tungsten steel edging',(.18,.235,.30),.74,.34,tex=True)
black=mat('Graphite',(.025,.04,.059),.54,.41)
rubber=mat('Elastomer',(.009,.016,.028),.12,.62)
steel=mat('Hydraulic chrome',(.49,.57,.63),.88,.23)
brass=mat('Warm service stripe',(.85,.31,.046),.54,.33)
copper=mat('Coolant line',(.52,.172,.054),.75,.32)
sky=mat('Guidance cyan',(.04,.66,1),.03,.31,3.4)
lamp=mat('Work light',(.76,.92,1),.04,.3,4)
warn=mat('Dock guidance amber',(1,.26,.025),.12,.3,2.7)
glass=mat('Panorama • single exterior pane',(.025,.105,.18),.64,.135,glass=True)
screen=mat('Navigation',(.012,.16,.23),.37,.19,.7)
ink=mat('Stencil',(.025,.065,.105),.24,.5)
def mesh(name,verts,faces):
    me=bpy.data.meshes.new(name);me.from_pydata(verts,[],faces);me.update()
    return me
boxmesh=mesh('MC · 1 m',[(x*.5,y*.5,z*.5) for z in [-1,1] for y in [-1,1] for x in [-1,1]],[(0,2,3,1),(4,5,7,6),(0,1,5,4),(1,3,7,5),(3,2,6,7),(2,0,4,6)])
cache={}
def part(name,me,p,m):
    k=(me.name,m.name)
    if k not in cache:
        data=me.copy();data.materials.append(m);cache[k]=data
    o=link(bpy.data.objects.new(name,cache[k]),P);o.location=v(p)
    return o
def bevel(o,b):
    if b>0:
        mo=o.modifiers.new('Edge radius','BEVEL');mo.width=b;mo.segments=2;mo.harden_normals=True
    return o
def box(p,d,m=white,b=.024,name='Panel'):
    k=tuple(round(i,4) for i in d)
    if k not in cache:
        me=boxmesh.copy()
        for vertex in me.vertices:
            vertex.co.x*=d[0];vertex.co.y*=d[2];vertex.co.z*=d[1]
        me.update();cache[k]=me
    return bevel(part(name,cache[k],p,m),min(b,min(d)*.31))
def cyl(a,b,r,m=steel,name='Line',N=16):
    if N not in cache:
        pts=[(cos(i*2*pi/N),sin(i*2*pi/N),z) for z in [-.5,.5] for i in range(N)]
        fc=[(i,(i+1)%N,(i+1)%N+N,i+N) for i in range(N)]+[tuple(reversed(range(N))),tuple(range(N,N*2))]
        cache[N]=mesh('Tube',pts,fc)
    o=part(name,cache[N],(Vector(a)+Vector(b))*.5,m)
    q=v(b)-v(a);o.scale=(r,r,q.length);o.rotation_euler=q.to_track_quat('Z','Y').to_euler()
    return o
def line(pts,r,m,name='Tube'):
    for a,b in zip(pts,pts[1:]):cyl(a,b,r,m,name)
def label(text,p,size,m=ink,side=0):
    t=bpy.data.curves.new(text,'FONT');t.body=text;t.size=size;t.space_character=1.08;t.align_x='CENTER';t.align_y='CENTER';t.extrude=.0015;t.materials.append(m)
    o=link(bpy.data.objects.new(text,t),P);o.location=v(p);o.rotation_euler=(pi/2,0,side*pi/2)
    return o
def ring(p,size,r,m):
    x,y,z=p
    for i in [-1,1]:
        box((x+i*(size-r)/2,y,z),(r,size,.16),m)
        box((x,y+i*(size-r)/2,z),(size-2*r,r,.16),m)
def axis(p,n,a,b,r,m):
    cyl(Vector(p)+Vector(n)*a,Vector(p)+Vector(n)*b,r,m,'Jet',24)
cells=hull()
C=col('10 _ IV hull · protected / 360')
for (x,y,z),k in cells.items():
    if k=='glass':continue
    if k=='frame':
        armor=pearl if z in [-5,3] else white
        box((x,y,z),(.978,.978,.976),armor,.041,'IV frame')
        if z in [-5,3,-2]:
            for i,n in enumerate([(1,0,0),(-1,0,0),(0,1,0),(0,-1,0)]):
                if (x+n[0],y+n[1],z) in cells:continue
                pos=Vector((x,y,z))+Vector(n)*.494
                dim=(.052,.975,.18) if n[0] else (.975,.052,.18)
                box(pos,dim,edge,.01,'Mk I band')
        if z==4 and y in [-3,3] and abs(x)<=2:
            box((x,y,4.489),(.85,.31,.05),edge)
            box((x,y,4.524),(.73,.065,.026),lamp if abs(x)>0 else sky)
        if z==4 and y in [-1,1] and abs(x)==4:
            for t in [-1,0,1]:box((x+t*.16,y,4.495),(.08,.56,.03),edge)
    elif k=='rcs':
        n=RCS[x,y,z];p=(x,y,z)
        box(p,(.948,)*3,edge,.07,'RCS')
        for a,b,r,m in [(.44,.52,.431,black),(.52,.57,.366,steel),(.57,.592,.31,rubber),(.592,.599,.187,brass),(.60,.61,.146,black)]:axis(p,n,a,b,r,m)
    elif k=='drive':
        box((x,y,z),(.98,)*3,black)
        for a,b,r,m in [(-.24,.1,.48,edge),(.1,.37,.414,steel),(.37,.53,.48,black),(.53,.56,.422,brass),(.56,.58,.364,rubber)]:axis((x,y,z),(0,0,-1),a,b,r,m)
    elif k in ('base','helm','machine','core','mate') or 'port' in k or k=='energy':continue
C=col('11 _ GT service ring · I/O / 48')
for (x,y,z),k in cells.items():
    if k in ['frame','drive','rcs','glass','helm','base']:continue
    box((x,y,z),(.971,)*3,edge if k=='mate' else (pearl if k=='machine' else brass),.039,k)
    if z==-3:
        box((x,y,z+.488),(.78,.78,.044),black)
        for s in range(4):box((x,y-.225+.15*s,z+.519),(.54,.068,.042),steel if s else sky)
    if z==-4 and k!='machine':
        n=Vector((-x/2 if abs(x)==2 else 0,-y/2 if y in (-2,2) else 0,0))
        axis((x,y,z),n,.47,.56,.37,black);axis((x,y,z),n,.56,.57,.28,sky)
C=col('12 _ Panorama 5 × 5  /  removable')
box((0,0,4.35),(4.986,4.986,.063),glass,.02,'25 linked panes')
ring((0,0,4.415),5.15,.156,black)
ring((0,0,4.507),5.32,.082,steel)
for sign in (-1,1):
    for other in (-1,1):
        box((sign*2.57,other*2.12,4.59),(.14,.72,.074),brass)
        box((sign*2.13,other*2.57,4.59),(.72,.14,.074),brass)
C=col('13 _ Cockpit · movable helm')
for y in [-2,-3]:box((0,y,2),(.96,.97,.946),edge)
box((0,-1,2),(.89,.92,.92),white,.06,'Helm')
box((0,-.51,2),(1.86,.11,.79),black)
for x in [-.62,0,.62]:
    box((x,-.225,2.18),(.58,.48,.095),edge)
    box((x,-.225,2.232),(.5,.412,.025),screen)
    for i in range(4):box((x-.07+i*.041,-.10-i*.073,2.25),(.25+.054*i,.018,.02),sky)
for x in [-1.22,1.22]:
    box((x,-1.22,.65),(.81,.28,.97),edge,.08)
    box((x,-.47,.31),(.80,1.39,.28),black,.09)
    box((x,.19,.33),(.61,.49,.29),pearl,.09)
    for y in [-.7,-.42,-.14]:box((x,y,.465),(.66,.17,.08),edge)
    box((x,-1.94,.62),(.25,1.43,.23),steel)
for s in [-1,1]:
    for y in [-1,1]:
        box((s*2.44,y*2.42,.23),(.16,.26,6.2),edge)
        box((s*2.34,y*2.30,.23),(.08,.05,6.10),lamp)
C=col('14 _ Hull trim · service rails')
for i in [-1,1]:
    box((4.493*i,0,1.27),(.068,1.28,2.95),bright)
    label('IA   /   01',(4.536*i,.1,1.29),.55,ink,i)
    label('M K   I      +      I V',(4.538*i,-.302,1.29),.145,edge,i)
    for j in [-1,1]:
        box((4.5*i,j*.86,1.16),(.055,.081,3.4),edge)
        for a in [-1,1]:
            x=(3.64+a*.097)*i;y=2.63*j
            cyl((x,y,-5.43),(x,y,3.14),.086,steel if a==1 else copper)
            for z in [-5,-3.35,-.85,1.4,2.8]:
                cyl((x,y,z-.083),(x,y,z+.083),.119,black)
        for z in [-4,-3,0,3]:
            box((4.509*i,j*1.05,z),(.076,.54,.81),black)
            for a in range(5):box((4.57*i,j*1.05,z-.278+.139*a),(.063,.421,.059),steel)
        box((i*4.525,j*.93,3.91),(.061,.441,.164),sky)
        for z in [-4.5,-3.1,2.87]:
            box((i*1.11,4.52*j,z),(.54,.072,1.05),edge)
            for a in range(5):box((i*1.11,4.574*j,z-.38+.19*a),(.441,.036,.074),black)
    for z in [-4,-2,0,2]:
        box((i*4.52,-.01,z if z<0 else z-3),(.081,.51,.13),brass)
    for x in [-1.48,1.48]:
        cyl((x,4.58*i,-5.46),(x,4.58*i,3.35),.064,steel)
        for z in [-5,-2,1.25,3.1]:
            box((x,4.51*i,z),(.201,.235,.148),edge)
    box((0,4.496*i,-1),(1.55,.05,3.82),edge)
    for z in range(-2,1):
        for j in range(5):box((0,i*4.552,z-.4+.2*j),(1.34,.073,.12),steel)
label('IA   •   01',(0,4.012,4.494),.43,ink)
P=dock
C=col('20 _ GT docking facility / 294 blocks')
for (x,y,z),k in port().items():
    m={'rib':pearl,'rail':black,'web':edge,'arm_base':edge,'sleeve':white}.get(k,brass)
    box((x,y,z),(.969,)*3,m,.045,k)
    if z==-8 and k=='rib':
        box((x,y,z+.482),(.86,.86,.05),edge)
        box((x,y,z+.508),(.68,.66,.035),pearl)
        if (x+y)%3==0:box((x,y,z+.543),(.46,.085,.067),lamp)
    if z==-12 and k!='sleeve' and max(abs(x),abs(y))==2:
        box((x,y,z-.51),(.744,.75,.14),black)
        box((x,y,z-.59),(.626,.55,.075),screen)
    if abs(x)==6 and z in [-8,-10,-12]:
        box((6.492*(x/6),y,z),(.078,.78,.78),white)
C=col('21 _ Feed manifolds and braces')
for i in (-1,1):
    for j in (-1,1):
        a=(6.34*i,3.13*j,-12.4);b=(4.10*i,5.27*j,-12.4)
        for z in [-12.28,-10,-8.06]:
            cyl((6.36*i,3.16*j,z),(4.13*i,5.32*j,z),.165,edge)
            cyl((6.05*i,3.03*j,z),(4.03*i,5.02*j,z),.068,steel)
        for z in [-11,-9]:
            cyl((6.31*i,3.12*j,z-1),(4.12*i,5.21*j,z+1),.09,steel)
            cyl((6.31*i,3.12*j,z+1),(4.12*i,5.21*j,z-1),.083,black)
            for x in [-2,-1,1,2]:
                cyl((x-.45,5.36*j,z+1),(x+.45,5.36*j,z-1),.094,steel)
            for k in range(3):
                y=(1.75+.32*k)*j
                cyl((6.55*i,y,z-1),(6.55*i,y,z+1),.123,copper if k==0 else steel)
        for t in range(3):
            z=-8.22-t*.51
            line([(i*5.86,j*3.54,z),(i*5.86,j*4.27,z),(i*4.48,j*5.61,z),(i*2.16,j*5.61,z)],.100,copper if not t else steel)
        for z in [-12.25,-10.06,-8.05]:
            box((i*6.556,j*2.08,z),(.205,1.07,.154),black)
        box((3.26*i,5.53*j,-9.875),(1.14,.22,4.78),edge)
        for t in range(7):
            box((3.26*i,5.70*j,-11.75+t*.62),(.935,.157,.28),brass if t%2==0 else black)
        box((5.22*i,4.41*j,-7.832),(.86,.55,.66),edge)
        box((5.22*i,4.41*j,-7.48),(.58,.266,.08),warn)
    box((6.57*i,0,-10),(.16,2.58,4.98),white)
    label('BERTH  01',(6.665*i,.26,-10),.62,ink,i)
    label('IV     /     ORBITAL   SERVICE',(6.67*i,-.41,-10),.211,ink,i)
    for t in [-1,1]:box((6.67*i,t*.971,-10),(.04,.193,4.8),edge)
    for y in [-3.12,3.12]:
        cyl((5.91*i,y,-12.43),(5.91*i,y,-7.27),.166,steel)
        cyl((5.91*i,y,-7.3),(5.91*i,y,-7.22),.156,sky)
C=col('22 _ Soft capture · 1 m stroke')
P=pivot('Soft capture guide',dock)
for t,d in [(1,-1.04),(57,-1.04),(88,.16),(102,0),(168,0)]:key(P,t,(0,0,d))
for z,m in [(-7.55,black),(-7.36,steel),(-7.15,edge),(-6.94,black),(-6.72,brass),(-6.585,steel)]:
    ring((0,0,z),4.30,.54,m)
for i in [-1,1]:
    for j in [-1,1]:cyl((2.28*i,2.28*j,-8.52),(2.28*i,2.28*j,-6.559),.139,steel)
C=col('23 _ Hydraulic arms · twin articulated clamps')
for i in (-1,1):
    P=dock
    ram=pivot('Hydraulic extension '+str(i),dock)
    for t,d in [(1,-1.47),(63,-1.47),(102,0),(168,0)]:key(ram,t,(0,0,d))
    for y in [-.86,.86]:
        P=dock
        box((5.08*i,y,-7.53),(1.64,.79,1.66),black)
        box((5.08*i,y,-6.55),(1.45,.71,.54),brass)
        cyl((5.31*i,y,-7.54),(5.31*i,y,-5.29),.276,edge)
        P=ram
        cyl((5.31*i,y,-5.41),(5.31*i,y,-3.64),.191,steel)
        P=dock
        for z in [-6.04,-5.36,-4.26]:
            cyl((5.31*i,y,z-.108),(5.31*i,y,z+.108),.314,black)
    for y in [-.41,.41]:
        cyl((5.96*i,y,-7.63),(5.96*i,y,-3.71),.103,copper)
    box((5.92*i,0,-5.46),(.46,1.57,3.40),white)
    box((6.17*i,0,-5.46),(.066,.741,2.74),edge)
    for t in range(8):box((6.216*i,0,-6.66+t*.339),(.043,.548,.137),brass if t%2 else black)
    P=ram
    cyl((5.38*i,-1.49,-3.6),(5.38*i,1.49,-3.6),.658,black)
    for j in [-1,1]:
        cyl((5.38*i,1.45*j,-3.6),(5.38*i,1.6*j,-3.6),.521,steel)
        cyl((5.38*i,1.6*j,-3.6),(5.38*i,1.69*j,-3.6),.298,brass)
    P=pivot(('Port' if i<0 else 'Starboard')+' clamp carriage',ram)
    for t,d in [(1,.84),(101,.84),(121,0),(168,0)]:key(P,t,(d*i,0,0))
    box((4.785*i,0,-3.6),(.528,1.36,1.45),edge)
    for j in [-1,1]:
        cyl((4.698*i,j*.29,-3.6),(5.49*i,j*.29,-3.6),.159,steel)
        box((4.577*i,j*.235,-3.60),(.16,.432,1.29),rubber)
    box((4.963*i,.74,-3.59),(.562,.104,1.31),brass)
    C2=C;C=col('24 _ Umbilical '+str(i))
    P=pivot('Coolant and power quick disconnect',dock)
    for t,d in [(1,-1.42),(122,-1.42),(145,0),(168,0)]:key(P,t,(0,0,d))
    for j in [-1,1]:
        x=3.92*i;y=.86*j
        cyl((x,y,-8.5),(x,y,-6.65),.224,steel)
        cyl((x,y,-6.898),(x,y,-6.57),.299,edge)
        cyl((x,y,-6.57),(x,y,-6.49),.25,sky)
        for off in [0,.48,.91]:cyl((x,y,-7.95+off),(x,y,-7.77+off),.26,brass if j>0 else copper)
    C=C2
C=col('90 _ Studio · reference only')
P=None
def point(o,at):
    o.rotation_euler=(v(at)-o.location).to_track_quat('-Z','Y').to_euler()
def light(p,at,power,size,color):
    d=bpy.data.lights.new('Softbox','AREA');d.energy=power;d.color=color;d.shape='DISK';d.size=size
    o=link(bpy.data.objects.new('Softbox',d));o.location=v(p);point(o,at)
light((-7,14,6),(0,0,-3),2900,10,(.91,.96,1))
light((12,7,-6),(0,0,-2),3550,9,(.67,.82,1))
light((-13,4,-14),(0,1,-7),2900,8,(1,.82,.64))
light((5,3,15),(0,0,0),1350,8,(.76,.88,1))
light((-14,-1,4),(0,0,-6),1120,7,(.57,.79,1))
light((0,1.88,1),(0,-1,2),49,1.8,(.31,.69,1))
light((0,-.1,-1),(0,0,-4),57,2,(1,.82,.59))
floor=box((0,-8,-3),(420,.18,420),mat('Studio floor',(.018,.029,.047),.245,.54),0,'Backdrop')
def cam(name,p,at,sz):
    d=bpy.data.cameras.new(name);d.type='ORTHO';d.ortho_scale=sz;d.clip_end=550
    o=link(bpy.data.objects.new(name,d));o.location=v(p);point(o,at);return o
cams={
 'hero':cam('01 / Captured',(-23,13,23),(0,0,-4.55),26.25),
 'interface':cam('02 / Approach',(-35,14,8),(0,0,-1.31),31.84),
 'cutaway':cam('03 / Longitudinal cut',(-34,5,7),(0,0,-3.86),23.5),
 'bow':cam('04 / Panorama',(-4,3,32),(0,0,4),16.4),
 'latch':cam('05 / Capture',(-16,8,2),(-3.6,0,-5.71),12.4)}
sc.camera=cams['hero']
for t,name in [(1,'Approach'),(57,'Guide ring extends'),(88,'Soft capture'),(102,'Seat collar'),(121,'Hard lock'),(145,'Transfer enabled')]:sc.timeline_markers.new(name,frame=t)
sc.frame_set(155)
for a in bpy.context.screen.areas:
    if a.type=='VIEW_3D':
        a.spaces.active.region_3d.view_perspective='CAMERA'
        a.spaces.active.region_3d.view_camera_zoom=12
        a.spaces.active.shading.color_type='MATERIAL'
        a.spaces.active.overlay.show_overlays=False
bpy.ops.wm.save_as_mainfile(filepath=str(HERE/'IA-IV-01.blend'),compress=True)
for shot in sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []:
    sc.camera=cams[shot];sc.frame_set(1 if shot=='interface' else 155)
    hidden=[]
    if shot=='cutaway':
        for o in sc.objects:
            if o.type=='MESH' and o.parent==ship and o.location.x<-.54:
                if o.users_collection[0].name.startswith(('10','14','11','13')):o.hide_render=True;hidden.append(o)
            if o.parent in (dock,) or (o.parent and o.parent.parent==dock):
                if o.location.x<-3.51 and o.users_collection[0].name.startswith('23'):
                    o.hide_render=True;hidden.append(o)
            if o.parent and o.parent.name.startswith('Port clamp'):
                o.hide_render=True;hidden.append(o)
    if shot=='bow':
        for o in sc.objects:
            if o.parent and o.parent!=ship:o.hide_render=True;hidden.append(o)
    sc.render.filepath=str(OUT/(shot+'.png'))
    bpy.ops.render.render(write_still=True)
    for o in hidden:o.hide_render=False
