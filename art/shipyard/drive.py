"""Five inert orbital drive displays, in metres. Local -Y points out of the dry coupling."""
from pathlib import Path
import sys, math
sys.path.insert(0,str(Path(__file__).resolve().parent))
from yard_mesh import *
import yard_mesh as ym
initialize(ROOT/'forge/src/main/resources/assets/immersiveastra/shipyard')
def collar(mat,y,r,thickness,depth,n=36,x=0,z=0):
    def ring(t,R):
        return [(x+R*cos(i*2*pi/n),-t,z+R*sin(i*2*pi/n)) for i in range(n)]
    a,b,c,d=ring(y,r),ring(y+depth,r),ring(y+depth,r-thickness),ring(y,r-thickness)
    for u,v in [(b,a),(c,b),(d,c),(a,d)]: bridge(mat,u,v,False)
def pipe(m,points,r):
    for a,b in zip(points,points[1:]):bar(m,a,b,r,n=8)
def pod(x,z,t,r,mode):
    # Recessed enamel vanes over a stepped graphite liner.
    def cyl(m,y,l,a,b):axial(m,-t-y,-t-y-l,a*r,b*r,x,z,32)
    cyl(1,0,.27,.78,.60)
    cyl(0,.25,.19,.61,.61)
    cyl(2,.40,.12,.65,.65)
    cyl(1,.52,.09,.60,.73)
    cyl(0,.61,.06,.73,.75)
    cyl(16 if mode>2 else 15,.68,.012,.44,.44)
    for i in range(3):
        collar(2 if i==2 else 1,t+.67+i*.12,(.82+.084*i)*r,.133*r,.13,32,x,z)
    collar(0,t+1.04,r,.075*r,.065,32,x,z)
    for i in range(12):
        a=i*pi/6
        pipe(7,[(x+cos(a)*r*k,-t-u,z+sin(a)*r*k) for k,u in [(.78,.06),(.68,.24),(.68,.47),(1,.98)]],.028*r)
for g in range(1,6):
    begin('drive_'+str(g))
    cube(1,(0,-.04,0),(2.78,.10,2.78),.035)
    axial(0,-.02,-1.15,1.23,.95,n=32)
    for x in [-1,1]:
        for z in [-1,1]:
            cube(4,(x*1.14,-.28,z*1.14),(.37,.54,.4),.065)
            cube(0,(x*1.14,-.55,z*1.14),(.24,.04,.22))
            axial(2,-.54,-.62,.076,x=x*1.14,z=z*1.14,n=6)
            bar(2,(x*1.15,-.42,z*1.15),(x*.71,-1.44,z*.71),.068)
    for i in range(12):
        a=i*pi/6
        def point(k,t,da=0):return (k*cos(a+da),-t,k*sin(a+da))
        for j in range(2):
            off=(j-.5)*.082
            pipe(2 if j else 7,[point(1.27,.08,off),point(1.27,.62,off),point(1.145,.78,off),point(1.145,1.19,off),point(.93,1.40,off)],.039)
        for t in [.32,.54,1.0]:
            bar(1,point(1.27 if t<.6 else 1.16,t,-.098),point(1.27 if t<.6 else 1.16,t,.098),.047)
        if i%3:
            bar(3,point(1.174,.14,.253),point(1.174,.7,.253),.157,n=8)
            bar(6,point(1.174,.70,.253),point(1.174,.765,.253),.125,n=8)
    for i in range(g+1):
        collar(2 if i%2==0 else 1,.79+i*.085,1.094,.13,.065)
    collar(9,1.23,1.178,.19,.11)
    axial(1,-1.33,-1.43,1.115,n=32)
    if g<=2:
        if g==1:pod(0,0,1.42,.98,g)
        else:
            for x,z in [(0,.596),(-.54,-.329),(.54,-.329)]:pod(x,z,1.42,.513,g)
    else:
        for j in range(g-1):
            t=1.45+j*.265
            radius=(1.24 if g==5 else 1.13)-.045*j
            collar(0,t,radius,.245,.205)
            collar(15 if g==3 else 16,t+.074,radius+.005,.19,.06)
            for i in range(12):
                a=(i+.5)*pi/6
                bar(3 if j%2==0 else 4,point(radius,t-.01),point(radius,t+.216),.078,n=6)
        if g==5:
            collar(2,2.529,1.18,.092,.09)
            collar(15,2.605,1.10,.031,.01)
            axial(0,-1.44,-1.55,.68,.41,n=32)
            axial(16,-1.55,-1.59,.325,n=32)
        else:pod(0,0,1.52,.57 if g==3 else .69,g)
    for x in [-1,1]:
        for z in [-1,1]:
            cube(3,(1.32*x,-.42,.375*z),(.134,.748,.66),.056)
            cube(2,(1.384*x,-.455,.394*z),(.032,.436,.375))
            cube(13 if x==1 else 14,(1.408*x,-.51,.394*z),(.022,.284,.04))
    finish()
    instance('drive_'+str(g),((g-3)*3.61,0,0))
apply_atlas()
# Studio proof sheet. Save separately so rebuilds never inflate the mod jar.
if '--' in sys.argv:
    out=Path(sys.argv[-1]);out.mkdir(parents=True,exist_ok=True)
    scene.world=bpy.data.worlds.new('soft fill')
    scene.world.color=(.075,.092,.124)
    def aim(obj,to):obj.rotation_euler=(Vector(to)-obj.location).to_track_quat('-Z','Y').to_euler()
    for xyz,power,size,c in [((-4,-7,8),2400,9,(.93,.97,1)),((6,-4,1),900,6,(.74,.88,1)),((2,3,6),3300,10,(1,.86,.69))]:
        bpy.ops.object.light_add(type='AREA',location=xyz)
        l=bpy.context.object;l.data.energy=power;l.data.shape='DISK';l.data.size=size;l.data.color=c;aim(l,(0,-1,0))
    bpy.ops.object.camera_add(location=(8,-24,10))
    cam=scene.camera=bpy.context.object;aim(cam,(0,-1.15,0));cam.data.type='ORTHO';cam.data.ortho_scale=18.9
    scene.render.engine='CYCLES';scene.cycles.samples=8;scene.cycles.use_denoising=True
    scene.render.resolution_x=2200;scene.render.resolution_y=770;scene.render.resolution_percentage=100
    scene.render.filepath=str(out/'Drive-series.png')
    bpy.ops.wm.save_as_mainfile(filepath=str(out/'Drive-series.blend'))
    bpy.ops.render.render(write_still=True)
