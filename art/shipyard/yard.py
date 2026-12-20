"""Blender --background --factory-startup --python art/shipyard/yard.py
Local coordinates: X starboard, Y toward free space, Z up. One unit = one EV metre.
Each GLB is one articulated link with its origin at the actual bearing.
"""
from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).resolve().parent))
from yard_mesh import *

initialize(ROOT / 'forge/src/main/resources/assets/immersiveastra/shipyard')

def conduit(m,points,r=.032,n=8):
    # Parallel transport a polygonal section along a rounded run, including its elbows.
    chain=[Vector(q) for q in points]
    path=[chain[0]]
    for i in range(1,len(chain)-1):
        p=chain[i]; a=chain[i-1]-p; b=chain[i+1]-p
        radius=min(r*3.6,a.length*.42,b.length*.42)
        u=p+a.normalized()*radius;v=p+b.normalized()*radius
        for t in (0,.25,.5,.75,1):path.append(u*(1-t)**2+p*(2*t*(1-t))+v*t*t)
    path.append(chain[-1])
    axis=(path[1]-path[0]).orthogonal().normalized()
    ring=None
    for j,pt in enumerate(path):
        tangent=(path[min(j+1,len(path)-1)]-path[max(0,j-1)]).normalized()
        axis=(axis-tangent*axis.dot(tangent)).normalized()
        normal=tangent.cross(axis)
        nxt=[pt+r*(cos(2*pi*k/n)*axis+sin(2*pi*k/n)*normal) for k in range(n)]
        if ring is not None:bridge(m,ring,nxt,False)
        ring=nxt

def hub(x,side):
    y=side*.495
    def cap(m,off,length,r,n):bar(m,(x,y+off*side,0),(x,y+(off+length)*side,0),r,n=n)
    cap(1,-.022,.038,.246,20)
    cap(2,.016,.019,.186,20)
    cap(0,.035,.018,.1,16)
    cap(9,.053,.017,.078,12)
    for j in range(8):
        a=2*pi*j/8
        dx=x+.211*cos(a);z=.211*sin(a)
        bar(3,(dx,y+.014*side,z),(dx,y+.043*side,z),.019,n=6)

# Cantilevered service rails, tool cabinets and the two fixed clamp carriages.
begin('ways')
for s in [-1,1]:
    x=s*5.78
    cube(1,(x,0,-2.42),(.52,18.6,.38))
    cube(2,(x,0,-2.2),(.32,18.5,.09))
    cube(5,(s*5.50,0,-2.41),(.045,18.6,.083))
    for y in [-8.9,-6,-3,0,3,6,8.9]:
        cube(1,(s*6.14,y,-2.75),(1.32,.34,.44),.06)
        bar(2,(x,y,-2.6),(6.42*s,y,-1.69),.085)
    for y in [-3,3]:
        cube(1,(s*3.23,y,-2.77),(4.76,.64,.5),.1)
        cube(2,(s*3.1,y,-2.48),(4.31,.28,.09))
        cube(4,(s*4.89,y,-2.44),(.64,.62,.21),.08)
    cube(1,(x,-7.66,-1.35),(1.19,2.22,1.57),.13)
    cube(0,(s*5.17,-7.66,-1.32),(.08,1.82,1.17))
    for y in [-8.65,-6.67]:
        cube(5,(s*5.12,y,-1.3),(.12,.13,1.4))
    cube(2,(x,-7.66,-.53),(1.26,2.27,.12),.07)
    for j in range(3):
        bar((4,2,8)[j],(s*(5.48+j*.28),-8.9,-.38),(s*(5.48+j*.28),-5.1,-.38),.073)
    # Recessed umbilical mast outside the bridge travel envelope.
    cube(1,(s*6.53,1.34,-1.14),(.38,.79,3.29),.08)
    cube(5,(s*6.19,1.34,.44),(.93,.64,.57),.07)
    for y,m in [(1.19,4),(1.49,8)]:
        bar(m,(s*6.31,y,-2.43),(s*6.31,y,.37),.088)
    for y in [-8.95,8.95]:
        cube(4,(x,y,-2.02),(.78,.54,.43),.06)
    # Insulated distribution lines and paired inspection flanges along each service rail.
    for j in range(3):
        x=s*(6.11+.101*j)
        z=-2.18+.106*j
        conduit((2,9,1)[j],[(x,-7.48,-1.73),(x,-6.24,-1.73),(x,-5.83,z),
                (x,6.86,z),(x,7.18,-1.83),(x,7.7,-1.83)],.042)
        for y in (-5.1,-1.7,2.55,6.1):axial(0,y-.044,y+.044,.061,None,x,z,8)
    for y in (-4.2,-.56,3.92,5.81):
        cube(2,(s*6.19,y,-2.27),(.55,.092,.12),.02)
        cube(9,(s*6.38,y,-2.11),(.065,.112,.31))
finish()
begin('shutter')
cube(9,(0,0,0),(.125,.875,1.087))
for j in range(4): cube(1,(-.07,-.19,j*.095-.31),(.032,.36,.035))
cube(4,(-.07,.31,0),(.03,.08,1.05))
finish()
begin('bridge')
for s in [-1,1]:
    x=s*5.78
    cube(1,(x,0,-1.85),(.86,2.92,.55),.18)
    for y in [-1.08,1.08]:
        bar(2,(x-.5,y,-1.9),(x+.5,y,-1.9),.265,n=10)
        bar(4,(x-.53,y,-1.9),(x+.53,y,-1.9),.137)
    for y in [-.54,.54]:
        cube(5,(x,y,.68),(.38,.31,4.84))
        cube(1,(s*5.79,y,2.98),(.7,.68,.46),.08)
        bar(5,(x,y,1.88),(s*4.32,y,2.95),.145,n=6)
    for k in range(4):
        z=-1.4+k*1.05
        bar(2,(x,-.5,z),(x,.5,z+.91),.087)
    cube(4,(x,0,-1.09),(.68,1.5,.84),.09)
    cube(0,(s*5.35,0,.56),(.28,1.16,1.44),.08)
    for k in range(5): cube(2,(s*5.13,0,k*.18+.21),(.22,.83,.061))
    cube(4,(s*4.67,0,3.17),(1.2,1.63,.73),.13)
    for k in range(4): cube(0,(s*(4.25+k*.25),0,3.554),(.12,1.35,.056))
for y in [-.54,.54]:
    for z in [2.86,3.53]: cube(5,(0,y,z),(11.7,.19,.15))
    for j in range(14):
        z=2.88 if j%2==0 else 3.52
        bar(2,(-5.6+j*.8,y,z),(-4.8+j*.8,y,6.4-z),.062,n=5)
cube(1,(0,0,2.87),(9.35,.52,.17))
cube(9,(0,0,3.27),(2.57,1.67,.82),.16)
for j in range(5): cube(1,(0,(j-2)*.195,3.71),(1.89,.098,.084))
for s in (-1,1):
    for j in range(3):
        y=-.25+.25*j
        conduit((9,2,8)[j],[(s*6.1,y,-1.24),(s*6.1,y,2.44),(s*5.39,y,3.41),(s*5.13,y,3.41)],.056)
    for z in (-.73,.38,1.55,2.25):cube(1,(s*6.1,0,z),(.17,.82,.088),.035)
    for j in range(3):
        z=3.02+.148*j
        conduit((9,8,2)[j],[(s*4.69,.19,z),(s*3.97,.19,z),(s*3.64,.51,z),
                (s*1.73,.51,z),(s*1.41,.28,z),(s*1.18,.28,z)],.042)
    for j in range(6):
        x=s*(1.5+j*.48)
        cube(1,(x,-.695,3.16),(.24,.068,.14),.015)
        cube(3,(x,-.736,3.16),(.16,.024,.083))
finish()
begin('work')
for s in [-1,1]:
    cube(13,(s*2.87,0,2.748),(2.35,.37,.092))
    cube(13,(s*5.52,0,-1.19),(.19,1.58,.09))
finish()
begin('warning')
for s in [-1,1]:
    bar(14,(s*4.78,0,3.59),(s*4.78,0,3.88),.148,.12)
    cube(14,(s*5.78,0,-1.47),(.74,2.23,.132))
finish()

# The two arm links are hinged about local Y. The inner actuator follows the elbow.
for name_,length,coat in [('upper',1.84,5),('wrist',1.51,9)]:
    begin(name_)
    for y in [-.27,.27]:
        bar(1,(0,y,0),(-length,y,0),.166,.12,6)
        cube(coat,(-length*.44,y,0),(length*.78,.26,.41),.072)
        bar(2,(-.21,y,.19),(-length+.13,y,.19),.058)
    for x in ([0,-length] if name_=="upper" else [-length]):
        bar(0,(x,-.46,0),(x,.46,0),.307,n=12)
        bar(4,(x,-.48,0),(x,.48,0),.22,n=12)
        bar(2,(x,-.5,0),(x,.5,0),.116)
    bar(0,(0,0,-.26),(-length*.55,0,-.34),.111)
    bar(2,(-length*.53,0,-.34),(-length,0,-.16),.064)
    for sign in (-1,1):
        if name_=='upper':hub(0,sign)
        hub(-length,sign)
        for j in range(2):
            y=sign*(.255+j*.089)
            z=.289+j*.07
            conduit((0,2)[j],[(-.06,y,.1),(-.18,y,z),(-.37,y,z+.037),
                    (-length+.28,y,z+.037),(-length+.13,y,.12)],.027,7)
        for fraction in (.27,.51,.72):
            x=-length*fraction
            cube(1,(x,sign*.308,.307),(.05,.205,.218))
            cube(3,(x,sign*.308,.42),(.065,.213,.023))
        for j in range(5):cube(0,(-length*.4-j*.063,sign*.405,.03),(.029,.013,.142))
    if name_=='wrist':
        bar(1,(-length,0,0),(-length-.43,0,0),.184,.102)
        bar(6,(-length-.4,0,0),(-length-.59,0,0),.094,.058)
    finish()
begin('arc')
bar(13,(0,0,0),(-.19,0,0),.065,.015,n=6)
for d in [-1,1]:
    bar(15,(-.18,0,0),(-.22,.16*d,.21*d),.023,.002,n=5)
finish()
begin('claw')
cube(1,(.13,0,-1.97),(.53,.84,.83),.08)
bar(4,(.13,0,-1.96),(.43,0,-.7),.265,.23,n=6)
bar(2,(.38,0,-.8),(.38,0,.25),.132)
cube(5,(.14,0,.03),(.56,1.08,.55),.1)
cube(0,(-.16,0,.03),(.12,1.01,.47),.03)
bar(1,(.28,-.46,-.69),(.28,.46,-.69),.23)
finish()
begin('hose')
for y,m in [(-.15,4),(.15,8)]:
    bar(m,(0,y,0),(-1,y,0),.091)
    for i in [.12,.49,.86]: bar(1,(-i,y,0),(-i-.05,y,0),.116)
finish()
begin('coupler')
for i in range(12):
    a=2*pi*i/12
    y=.274*cos(a);z=.274*sin(a)
    bar(0,(-.021,y,z),(.135,y,z),.024,n=6)
    bar(9,(-.043,y,z),(-.018,y,z),.03,n=6)
for j in range(3):bar(0,(.245+j*.085,0,0),(.268+j*.085,0,0),.297-j*.008,n=16)
bar(2,(0,0,0),(.53,0,0),.295,.25)
bar(4,(0,0,0),(.11,0,0),.326)
bar(1,(.11,0,0),(.19,0,0),.313)
finish()
def jets():
    begin('plume')
    for y,t,r,k in [(0,-2.4,.62,15),(0,-1.08,.74,16)]:
        axial(k,y,t,r,.02,n=10)
    finish()
jets()

# EV has a foil insulated survey bus, sensor mast and segmented solar blankets.
begin('probe_0')
axial(1,-3.37,3.12,.68)
for y in [-2.85,-.98,.94,2.8]:
    axial(6,y-.13,y+.13,1.03)
for s in [-1,1]:
    bar(2,(s*.97,-3,0),(s*.97,2.98,0),.125)
finish()
begin('probe_1')
for y in [-2.03,0,2.01]:
    axial(6,y-.83,y+.83,1.3,n=8)
    axial(3,y-.18,y+.18,1.35,n=8)
axial(2,-3.93,-2.96,1.02,1.22)
bell(0,0,.87,-4.65)
axial(9,2.9,3.34,1.37)
axial(0,3.34,3.94,.87,.75)
axial(12,3.94,3.97,.62)
finish()
begin('probe_2')
for s in [-1,1]:
    bar(2,(s*1.1,0,0),(s*4.35,0,0),.077)
    for j in range(3):
        x=s*(2+j*.95)
        cube(1,(x,0,.075),(.927,4.23,.095))
        for i in range(4):
            cube(11,(x,(i-1.5)*1.03,.129),(.868,.983,.037))
        for t in [-1,1]: cube(6,(x+t*.39,0,.15),(.036,4.09,.015))
    cube(3,(s*1.12,1.99,.87),(.41,.74,.46),.09)
bar(2,(0,-.6,1),(0,-.6,1.5),.14)
bar(3,(0,-.6,1.4),(0,-.6,1.85),.24,1.11,n=16,cap=False)
bar(1,(0,-.6,1.4),(0,-.6,2.16),.047)
finish()
def windows(y,x,z,count):
    for s in [-1,1]:
        cube(0,(x*s,y,z),(.1,count*.421+.24,.436),.04)
        for j in range(count):
            cube(12,((x+.061)*s,y+(j-(count-1)*.5)*.421,z),(.043,.255,.197))
def cockpit(y,x,z):
    shape(10,[(y-.74,x,.21,z),(y-.41,x*.92,.38,z+.075),(y+.4,x*.71,.31,z),(y+1.01,x*.39,.18,z-.21)])
    for s in [-1,1]:
        bar(3,(s*x*.72,y-.65,z+.27),(s*x*.16,y+1,z-.075),.045)
        bar(12,(s*x*.76,y+.3,z+.08),(s*x*.46,y+.77,z-.125),.044)
    bar(1,(0,y-.68,z+.42),(0,y+1,z-.04),.035)

# IV has a delta-wing crew shuttle and a four-legged short-body lander.
begin('shuttle_0')
shape(1,[(-5.83,1.33,.46,-.28),(-3.1,1.62,.61,-.23),(3.58,1.04,.44,-.13),(6.12,.39,.25,-.06)])
for s in [-1,1]:
    bar(2,(s*.69,-5,.42),(s*.69,3.44,.42),.117)
finish()
begin('shuttle_1')
shape(3,[(-5.46,1.31,.74,.05),(-3.91,1.61,1.13,.14),(.24,1.52,1.21,.17),(3.84,1.07,.87,.26),(6.11,.45,.38,.05)])
shape(1,[(6.1,.458,.396,.05),(6.52,.185,.25,.02)])
for s in [-1,1]:
    bell(s*.76,0,.679,-6.11)
    cube(4,(s*1.584,-1.66,-.24),(.14,4.32,.44),.06)
    bar(1,(s*1.03,-3.83,.93),(s*1.03,-.18,1.04),.084)
for y in [-3.89,-2,-.15]: cube(9,(0,y,1.32),(1.97,.083,.099))
windows(-1.62,1.578,.51,8)
cockpit(3.41,.96,1.02)
finish()
begin('shuttle_2')
for s in [-1,1]:
    rows=[(-5.39,1.13),(-4.39,4.38),(-3.44,4.48),(2.51,1.19)]
    for h,m in [(-.27,1),(-.104,9)]:
        ring=[(s*x,y,h) for y,x in rows][::s]
        bridge(m,ring,[(x,y,z+.139) for x,y,z in ring])
    axial(4,-4.93,-2.61,.367,.292,s*3.62,.135,8)
    axial(1,-2.62,-2.03,.294,.08,s*3.62,.135,8)
    bar(1,(s*3.61,-4.84,0),(s*3.95,-5.19,1.33),.174,.109,6)
    bar(14,(s*3.93,-5.18,1.31),(s*3.95,-5.21,1.43),.097)
    bar(4,(s*1.3,1.94,.025),(s*4.42,-3.69,.025),.079)
finish()
begin('lander_0')
axial(1,-2.84,2.89,1.05,n=8)
for y in [-1.95,1.84]: axial(4,y-.18,y+.18,1.49,n=8)
finish()
begin('lander_1')
axial(6,-2.87,-1.21,1.79,n=8)
axial(9,-1.31,1.76,1.84,n=8)
axial(3,1.76,3.42,1.84,1.09,n=8)
axial(0,3.41,3.59,1.11,n=8)
axial(2,3.58,3.8,.79,n=8)
windows(.67,1.7,.17,4)
cockpit(1.51,1.07,1.49)
bell(0,0,1.22,-3.88)
finish()
begin('lander_2')
for a in [-1,1]:
    for b in [-1,1]:
        x,z=a*1.28,b*1.23
        axial(1,-2.74,.78,.462,None,x,z,8)
        axial(5,-1.92,-1.61,.493,None,x,z,8)
        end=(a*2.99,-3.94,b*2.07)
        for y in [-2.41,-.27]:bar(2,(x,y,z),end,.098)
        axial(1,-4.12,-3.94,.433,.23,end[0],end[2],8)
finish()

# LuV split-spine freighter. The containers, cryostats and drive cluster are distinct meshes.
begin('freighter_0')
cube(1,(0,0,0),(1.69,13.74,1.29),.21)
for s in [-1,1]:
    cube(2,(s*.78,0,.79),(.29,13.51,.32))
    for k in range(5):
        y=-5.2+k*2.6
        cube(1,(s*1.25,y,-.43),(2.58,.32,.41))
        bar(9,(s*.54,y,1.17),(s*2.51,y,-.43),.109)
for y in [-5.62,5.43]:
    shape(1,[(y-.48,2.41,1.46,.13),(y+.48,2.41,1.46,.13)])
finish()
begin('freighter_1')
for s in [-1,1]:
    for z in [-.59,.68]:
        bell(s*1.37,z,.604,-7.51)
        axial(2,-7.04,-5.98,.71,.75,s*1.37,z)
        axial(4,-6.67,-6.41,.773,None,s*1.37,z)
    for x in [1.13,2.08]:
        axial(9,-4.86,4.87,.463,None,s*x,-1.11,10)
        for y in [-4.71,-2.53,0,2.53,4.71]: axial(8,y-.102,y+.102,.494,None,s*x,-1.11,10)
shape(3,[(4.96,2.27,1.31,.09),(6.58,2.31,1.36,.11),(7.76,1.61,.95,.14)])
shape(8,[(6.52,2.34,1.38,.1),(6.79,2.24,1.31,.1)])
cube(1,(0,6.11,1.47),(3.6,1.83,.81),.23)
cube(9,(0,6.13,1.94),(3.81,1.98,.21),.29)
for j in range(-4,5): cube(12,(.346*j,7.039,1.65),(.269,.049,.201))
windows(5.82,2.302,.43,3)
axial(1,7.72,7.97,.65)
axial(2,7.95,8.03,.53)
finish()
begin('freighter_2')
for side in (-1,1):
    for j in range(3):
        x=side*(.39+.116*j)
        conduit((2,3,1)[j],[(x,-5.39,1.26),(x,-4.81,1.51+j*.03),(x,3.92,1.51+j*.03),
                (x,4.35,1.28),(x,5.57,1.28)],.043,8)
    for k in range(8):
        y=-4.47+k*1.12
        cube(1,(side*.504,y,1.422),(.408,.053,.42))
        cube(9,(side*.504,y,1.643),(.411,.067,.028))
    for k in range(4):
        y=-3.88+2.59*k
        cube(0,(side*1.89,y,1.326),(1.27,1.57,.032),.065)
        for j in range(6):cube(9,(side*1.89,y-.625+.25*j,1.352),(1.18,.203,.035),.016)
        for j in (-1,1):cube(2,(side*1.89,y+j*.822,1.315),(1.4,.057,.151))

for s in [-1,1]:
    for k in range(4):
        y=-3.88+2.59*k
        x=s*1.81
        m=(4,8,9,7)[(k+(1 if s<0 else 0))%4]
        cube(m,(x,y,.364),(1.84,2.34,1.744),.132)
        for t in [-1,1]:
            cube(1,(x,y+t*1.11,.39),(1.94,.112,1.814),.04)
            cube(5,(s*2.788,y+t*1.11,.91),(.049,.122,.58))
        for j in range(4): cube(m,(s*2.767,y+(j-1.5)*.43,.37),(.126,.16,1.57))
        cube(3,(s*2.841,y-.41,.87),(.04,.793,.191))
        cube(2,(x,y,1.263),(1.61,.097,.093))
    cube(8,(s*.63,-.04,1.09),(.36,9.9,.26))
    bar(2,(s*2.46,-5.68,.17),(s*3.94,-5.68,.17),.132)
    cube(1,(s*3.58,-3.59,.13),(.91,6.26,.28),.13)
    for i in range(8): cube(11,(s*3.58,-6.25+i*.755,.291),(.804,.661,.067))
    cube(14,(s*3.58,-6.68,.14),(.69,.13,.16))
finish()

# Source assembly and a reproducible preview. The open mock trusses are for scale only;
# the actual load-bearing structure is the GT block pattern, never exported to GLB.
for k in range(3): instance('freighter_'+str(k))
instance('ways')
for k in ['bridge','work','warning']:instance(k,(0,-2,0))
for s in [-1,1]:
    spin=pi if s==-1 else 0
    for y in [-3,3]:instance('claw',(s*2.95,y,0),spin)
    for y in [-.44,.44]:instance('shutter',(s*5.078,-7.66+y,-1.32),spin)
    instance('upper',(s*5.12,-2,.6),spin,.76)
    instance('wrist',(s*(5.12-1.84*cos(.76)),-2,.6+1.84*sin(.76)),spin,-.24)
    instance('coupler',(s*2.74,1.34,.44),spin)
    instance('hose',(s*5.79,1.34,.44),spin,0,(2.68,1,1))
scene.render.engine='CYCLES'
scene.cycles.samples=8
scene.cycles.use_denoising=True
scene.render.resolution_x=1440
scene.render.resolution_y=936
scene.render.resolution_percentage=100
scene.world=bpy.data.worlds.new('Orbital ambient')
scene.world.color=(.042,.068,.122)
for p,energy,size,color in [((5,9,14),3400,8,(.91,.96,1)),((-10,2,4),2200,7,(.76,.85,1)),((7,-9,6),2700,6,(1,.91,.78))]:
    bpy.ops.object.light_add(type='AREA',location=p)
    o=bpy.context.object
    o.rotation_euler=(-Vector(p)).to_track_quat('-Z','Y').to_euler()
    o.data.energy,o.data.shape,o.data.size,o.data.color=energy,'DISK',size,color
bpy.ops.object.camera_add(location=(19,13,12))
cam=scene.camera=bpy.context.object
cam.rotation_euler=(-Vector(cam.location)).to_track_quat('-Z','Y').to_euler()
cam.data.type='ORTHO'
cam.data.ortho_scale=26
scene.view_settings.view_transform='AgX'
# Match the runtime albedo atlas for the source file and the review render.
apply_atlas()
scene.render.filepath='//dry_dock.png'
bpy.ops.wm.save_as_mainfile(filepath=str(Path(__file__).with_name('shipyard.blend')),compress=True)
print('EXPORTED',len(parts),'parts',flush=True)
bpy.ops.render.render(write_still=True)

# Service detail plate. The original articulated hierarchy is preserved in the blend.
cam.location=(9,-6.7,4.23)
cam.rotation_euler=(Vector((4.12,-2,1.18))-cam.location).to_track_quat('-Z','Y').to_euler()
cam.data.ortho_scale=5.4
scene.render.filepath='//service_detail.png'
bpy.ops.render.render(write_still=True)
cam.location=(19,13,12)
cam.rotation_euler=(-Vector(cam.location)).to_track_quat('-Z','Y').to_euler()
# Orthographic lineup, with the same material slots and light rig as the dry dock.
for obj in list(scene.collection.objects):
    if obj.type=='MESH':
        obj.hide_render=True
for model,u,v,scale in [('probe',-7.8,4.75,1.05),('shuttle',7.9,4.75,.94),
                        ('lander',-7.8,-4.7,1.13),('freighter',7.9,-4.7,.84)]:
    location=cam.rotation_euler.to_quaternion()@Vector((u,v,0))
    for segment in range(3):
        instance(model+'_'+str(segment),location,spin=.17,scale=(scale,scale,scale))
cam.data.ortho_scale=32
scene.render.resolution_x=1664
scene.render.resolution_y=1092
scene.render.filepath='//orbital_fleet.png'
bpy.ops.render.render(write_still=True)
