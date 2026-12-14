"""Run with Blender in background mode. All industrial shapes are authored here, in metres."""
from pathlib import Path
import sys, json, zipfile
sys.path.insert(0,str(Path(__file__).resolve().parent))
from yard_mesh import *

BASE=Path(__file__).resolve().parent
target=BASE/'industrial'
library=target/'ships'
library.mkdir(parents=True,exist_ok=True)
# Share the existing 17 material slots. Only this optional pack replaces the enamel atlas.
PAINT=[
    ('rubber','161b1f',.14,.66), ('gunmetal','363e44',.81,.47), ('bare_steel','879398',.88,.36),
    ('ivory','e3ddc5',.23,.45), ('vermilion','bb3e25',.34,.48), ('signal','e4a331',.28,.42),
    ('brass','af7840',.76,.32), ('field_green','626c51',.26,.56), ('deep_olive','3c493e',.38,.52),
    ('ash','a2aa9f',.27,.52), ('windshield','17313a',.45,.127), ('photovoltaic','223f4b',.57,.21),
    ('status','92daf1',.27,.22), ('flood','ffe7b9',.22,.22), ('amber','ff580f',.08,.32),
    ('plasma','5aa4da',.08,.28), ('ion','dcfaff',.08,.22)]
initialize(target/'sections', PAINT)

def panel(m,x,y,z,w,l,h,ch=.035):cube(m,(x,y,z),(w,l,h),ch)
def pipe(m,*chain,r=.039,n=6):
    for a,b in zip(chain,chain[1:]):bar(m,a,b,r,n=n)
def rail(x,a,b,z,h=.33,paint=5,count=3):
    pipe(paint,(x,a,z),(x,a,z+h),(x,b,z+h),(x,b,z),r=.033)
    for j in range(1,count):
        y=a+(b-a)*j/count
        bar(paint,(x,y,z),(x,y,z+h),.027,n=5)
    bar(paint,(x,a,z+h*.45),(x,b,z+h*.45),.019,n=5)
def ribs(x,y,z,l,h,count,paint=1):
    for i in range(count):
        panel(paint,x,y-l*.5+(i+.5)*l/count,z,.092,.066,h,0)
def grille(x,y,z,l,h):
    panel(0,x,y,z,.084,l,h)
    s=1 if x>=0 else -1
    for i in range(5):panel(2,x+s*.051,y,z+(.36-.18*i)*h,.068,l*.89,.042,0)
def hazard(x,y,z,l,h):
    # Welded edge guard with flush, diagonally painted stripes on both faces.
    panel(0,x,y,z,.09,l,h,0)
    for s in [-1,1]:
        for i in range(5):
            k=l/5
            p=y-l*.5+k*i
            q=x+.047*s
            solid(5,[(q,p,z-h*.5),(q,p+.46*k,z-h*.5),(q,p+.98*k,z+h*.5),(q,p+.52*k,z+h*.5)],[(0,1,2,3)[::s]])
digits={'0':'111101101101111','1':'010110010010111','2':'111001111100111','3':'111001111001111',
        '4':'101101111001001','5':'111100111001111','6':'111100111101111','7':'111001010010010',
        '8':'111101111101111','9':'111101111001111'}
def stencil(x,y,z,txt,size=.1,paint=3):
    s=1 if x>0 else -1
    for j,c in enumerate(txt):
        for i,b in enumerate(digits[c]):
            if b=='0':continue
            u=y+s*(i%3+j*4-len(txt)*2+1)*size
            v=z+(2-i//3)*size
            t=size*.506
            solid(paint,[(x,u-t,v-t),(x,u+t,v-t),(x,u+t,v+t),(x,u-t,v+t)],[(0,1,2,3)[::s]])
def lightbar(x,y,z,n=3):
    panel(0,x,y,z,.23*n+.09,.16,.235)
    for i in range(n):
        a=x+(i-(n-1)/2)*.23
        axial(2,y+.066,y+.109,.101,None,a,z,8)
        axial(13,y+.11,y+.121,.079,None,a,z,8)
def cab(x,y,z,w,h,m,windows=3):
    # y is front plane, z is cab floor. Deep window rebates and split windshields.
    panel(m,x,y-1,z+h*.5,w,2,h,.15)
    panel(1,x,y-1,z+.084,w+.14,2.11,.18,.13)
    panel(0,x,y-.96,z+h*.672,w+.03,2.017,h*.425,.18)
    panel(m,x,y-1,z+h*.94,w+.18,2.16,h*.126,.13)
    panel(9,x,y-1.19,z+h+.073,w*.64,1.11,.153,.081)
    for j in range(windows):
        dx=x+(j-(windows-1)*.5)*(w-.29)/windows
        panel(10,dx,y+.063,z+h*.681,(w-.41)/windows,.058,h*.364,.021)
        panel(2,dx,y+.102,z+h*.842,(w-.51)/windows,.033,.028,0)
        bar(1,(dx-.15,y+.124,z+h*.501),(dx+.09,y+.124,z+h*.66),.017,n=5)
    for s in [-1,1]:
        a=x+s*w*.5
        panel(10,a+s*.033,y-.66,z+h*.68,.055,.84,h*.35)
        panel(10,a+s*.033,y-1.495,z+h*.68,.055,.57,h*.35)
        panel(1,a+s*.055,y-1.257,z+h*.35,.063,.262,.074)
        panel(1,a+s*.067,y-.716,z+.041,.211,1.29,.074)
        bar(2,(a+s*.071,y-.183,z+.19),(a+s*.071,y-.183,z+h*.85),.034,n=6)
        lightbar(a-s*.49,y+.037,z+h*.28,2)
    panel(0,x,y+.019,z+h*.256,w*.28,.091,h*.183)
    for j in range(3):panel(2,x,y+.079,z+h*.256+(j-1)*.078,w*.25,.049,.03)
    panel(1,x,y+.158,z+.082,w+.11,.246,.221,.072)
    for s in [-1,1]:
        panel(4,x+s*w*.341,y+.219,z+.105,.26,.207,.249,.043)
    for a in (x-w*.35,x+w*.35):
        bar(1,(a,y-1.75,z+h),(a,y-1.75,z+h+.083),.113,n=8)
        bar(14,(a,y-1.75,z+h+.083),(a,y-1.75,z+h+.223),.082,.073,8)
def keel(a,b,w,z):
    for s in [-1,1]:
        for t in [-1,1]:panel(1,s*w,a+(b-a)/2,z+t*.202,.354,b-a,.112)
        panel(2,s*w,a+(b-a)/2,z,.192,b-a,.37)
    for i in range(6):
        y=a+(b-a)*(i+.5)/6
        panel(1,0,y,z+.28,2*w+.42,.224,.17)
        for s in [-1,1]:panel(6,s*(w+.134),y,z,.133,.174,.39)
def row_of_bolts(x,y,z,step,count):
    for k in range(count):
        panel(2,x,y+step*(k-(count-1)/2),z,.073,.083,.087,0)
def toolbox(x,y,z,w,l,h,m):
    s=1 if x>0 else -1
    panel(m,x,y,z,w,l,h,.073)
    panel(1,x,y,z+h*.5,w+.033,l+.02,.066,.052)
    for k in [-1,1]:
        panel(2,x+s*(w*.5),y+k*l*.29,z+.18*h,.063,.113,.19)
def service(x,y,z,m):
    s=1 if x>0 else -1
    panel(0,x,y,z,.104,1.12,1.43)
    panel(m,x+.063*s,y,z,.077,1.02,1.35)
    panel(10,x+.108*s,y,z+.284,.054,.76,.438)
    panel(2,x+.11*s,y+.27,z-.132,.07,.25,.047)
    for k in [-1,1]:bar(5,(x+.147*s,y+k*.545,z-.57),(x+.147*s,y+k*.545,z+.554),.038,n=6)
    panel(1,x+.15*s,y,z-.767,.414,1.228,.104)
def reservoir(x,y,z,r,l,m):
    axial(m,y-l/2,y+l/2,r,None,x,z,10)
    for s in [-1,1]:
        t=y+s*l*.5
        axial(2,t,t+.14*s,r*.969,r*.694,x,z,10)
        axial(1,t+.14*s,t+.193*s,r*.427,None,x,z,8)
        t=y+s*l*.31
        axial(1,t-.07,t+.07,r*1.074,None,x,z,10)

# 06. Instrument sled. A latticed instrument cradle, a folding solar blanket and two optical heads.
begin('probe_0')
keel(-3.72,3.23,.841,-.55)
for s in [-1,1]:
    panel(5,s*1.13,-.117,.051,.122,6.59,.134)
    for j in range(5):
        y=-3.4+j*1.32
        bar(2,(1.11*s,y,-.687),(1.11*s,y+1.244,.64),.046)
finish()
begin('probe_1')
for j,m in enumerate([7,9,5]):
    y=-2.34+j*2.095
    panel(m,0,y,.17,2.32,2.038,1.616,.116)
    panel(1,0,y,.994,2.391,2.031,.103,.066)
    for s in [-1,1]:
        if j==1:
            panel(1,1.17*s,y,.643,.09,1.159,.641)
            stencil(s*1.22,y,.651,'06',.10)
        else:grille(s*1.18,y,.268,1.442,.839)
axial(1,-3.92,-3.26,.973,.784)
bell(0,0,.87,-4.65)
for s in [-1,1]:
    axial(1,2.78,3.62,.51,None,s*.61,.229,8)
    axial(2,3.56,3.79,.545,None,s*.61,.229,8)
    axial(10,3.79,3.815,.434,None,s*.61,.229,8)
    axial(12,3.816,3.829,.184,None,s*.61,.229,8)
finish()
begin('probe_2')
for s in [-1,1]:
    bar(1,(s*.81,-.28,.105),(s*4.44,-.28,.105),.106)
    for k in range(3):
        x=s*(1.923+k*.952)
        panel(2,x,-.28,.272,.932,3.36,.124)
        for j in range(4):panel(11,x,-1.52+.827*j,.351,.851,.777,.042)
    pipe(5,(s*1.172,2,1.01),(s*1.172,2,1.27),(s*1.172,.37,1.27),(s*1.172,.37,1.01))
panel(8,0,.11,1.17,1.62,1.55,.287)
bar(1,(0,0,1.29),(0,0,1.711),.308,.243)
panel(3,0,0,1.84,1.44,.341,.44)
for j in [-1,1]:panel(0,j*.599,.161,1.84,.158,.124,.273)
finish()

# 27. Pressurised shift shuttle. Broad glazed locomotive cab, passenger saloon and guarded machinery.
begin('shuttle_0')
keel(-5.49,5.91,1.024,-1.007)
panel(8,0,-.04,-.522,2.84,10.96,.42,.207)
for s in [-1,1]:
    panel(4,s*1.391,-.13,-.557,.179,10.847,.164)
    for y in [-3.56,-1.635,.29,2.215]:panel(2,s*1.13,y,.16,.155,.167,1.94)
finish()
begin('shuttle_1')
panel(3,0,.063,.116,3.096,7.70,1.858,.23)
panel(4,0,.063,.633,3.169,7.62,.858,.153)
panel(1,0,.063,1.076,3.229,7.722,.151,.137)
cab(0,5.98,-.722,3.201,1.963,4,4)
panel(1,0,-4.426,.05,3.55,1.589,2.012,.173)
for s in [-1,1]:
    bell(s*.76,0,.679,-6.11)
    for j in range(5):
        y=-2.562+j*1.034
        panel(0,s*1.609,y,.63,.064,.856,.617)
        panel(10,s*1.652,y,.63,.034,.781,.544)
        panel(2,s*1.677,y,.847,.04,.739,.016)
    panel(4,s*1.56,.09,-.162,.105,7.21,.175)
    service(1.616*s,2.93,.123,4)
    grille(1.777*s,-4.4,.24,1.161,1.041)
finish()
begin('shuttle_2')
for s in [-1,1]:
    for y in [-2.22,-.68,.86]:
        toolbox(1.85*s,y,-.835,.723,1.462,.681,8)
    reservoir(s*1.85,-4.294,-.68,.396,1.817,9)
    hazard(2.224*s,-.691,-.878,1.195,.312)
    panel(3,s*1.672,-3.392,.391,.13,.761,1.189)
    stencil(1.745*s,-3.392,.429,'27',.091,1)
    rail(s*1.207,-3.49,2.992,1.14,.319,2,5)
    pipe(6,(s*2.02,-4.83,-.1),(s*2.02,-3.504,-.1),(s*1.62,-3.12,-.1),r=.056)
    row_of_bolts(s*1.618,-.682,-.32,.531,10)
for y in [-2.32,-.109,2.036]:
    panel(9,0,y,1.221,1.901,1.688,.204,.082)
    for j in range(5):panel(1,0,y+.172*(j-2),1.34,1.464,.085,.07)
lightbar(0,5.929,1.313,4)
finish()

# 41. Surface work tender. Squat toolbox chassis with four braced legs and replaceable dampers.
begin('lander_0')
keel(-3.32,2.886,1.01,-.88)
for y in [-2.62,-.35,1.57]:
    panel(1,0,y,.04,4.16,.308,1.91)
    panel(9,0,y,.22,3.95,.334,.152)
finish()
begin('lander_1')
panel(8,0,-.68,-.014,3.571,4.552,1.997,.194)
panel(5,0,-.706,.129,3.621,4.31,.419,.087)
cab(-.56,3.234,-.731,2.58,2.131,5,3)
panel(8,1.31,2.071,.159,1.05,1.274,1.834,.099)
grille(1.847,2.058,.28,.911,1.183)
lightbar(1.321,2.745,.698,3)
for s in [-1,1]:
    reservoir(s*.861,-1.054,1.21,.481,3.145,3)
    grille(s*1.831,-.315,.08,1.314,1.244)
    panel(5,s*1.846,-1.991,.17,.092,1.513,1.345)
    stencil(s*1.898,-1.991,.17,'41',.143,0)
    row_of_bolts(s*1.895,-1.991,-.379,.25,5)
bell(0,0,1.22,-3.88)
finish()
begin('lander_2')
for s in [-1,1]:
    for t in [-1,1]:
        a=(1.63*s,.758,.758*t)
        b=(2.791*s,-2.11,1.818*t)
        c=(2.983*s,-3.911,1.981*t)
        bar(1,a,b,.192,.167,6)
        bar(5,(1.84*s,.31,.916*t),(2.65*s,-1.81,1.661*t),.218,.197,6)
        bar(1,(1.38*s,-2.608,.53*t),b,.18)
        bar(2,(1.84*s,-2.436,.945*t),b,.127)
        bar(2,b,c,.126)
        bar(4,b,(2.864*s,-2.954,1.897*t),.231,.214)
        axial(1,-4.216,-3.967,.501,.33,s*2.983,1.981*t,8)
        axial(5,-4.253,-4.182,.506,None,s*2.983,1.981*t,8)
        axial(1,-4.03,-3.84,.207,None,s*2.983,1.981*t,8)
    pipe(2,(s*.54,-1.11,1.59),(s*.54,-1.11,1.97),(s*.54,-2.21,1.97),(s*.54,-2.21,1.52),r=.054)
panel(0,1.262,1.08,1.184,.681,.843,.606)
bar(2,(1.26,1.08,1.461),(1.26,1.08,2.359),.052)
bar(14,(1.26,1.08,2.342),(1.26,1.08,2.472),.067)
finish()

# 83. Double-spine ore carrier. Low engine house, off-centre driving cab, ribbed tip bins.
begin('freighter_0')
keel(-6.52,7.55,1.88,-1.04)
panel(8,0,.154,-.238,4.712,13.72,.602,.27)
for s in [-1,1]:
    panel(4,s*2.374,.27,-.274,.14,13.02,.154)
    panel(2,s*2.041,.12,.127,.337,13.581,.132)
    for j in range(9):
        y=-5.865+j*1.471
        panel(1,s*2.376,y,-.418,.207,.206,.884)
        bar(2,(s*2.309,y,-.65),(s*2.545,y,-.65),.111,n=8)
finish()
begin('freighter_1')
panel(1,0,-5.957,-.012,5.175,1.928,2.531,.19)
panel(7,0,-5.733,1.071,5.453,2.382,.624,.163)
for s in [-1,1]:
    for z in [-.59,.68]:bell(s*1.37,z,.604,-7.51)
    grille(2.612*s,-5.888,.074,1.619,1.026)
    panel(7,1.203*s,-6.039,1.538,1.856,1.453,.386,.063)
    for j in range(6):panel(0,1.24*s,-6.037+.17*(j-2.5),1.743,1.283,.084,.055)
    for j in range(3):
        y=-3.112+j*3.13
        reservoir(s*2.019,y,-1.248,.587,2.743,9)
    pipe(6,(s*2.399,-5.92,-.822),(s*2.622,-5.636,-.744),(s*2.622,4.417,-.744),(s*2.212,5,-.32),r=.065)
panel(8,0,5.957,.213,5.466,2.784,1.201,.123)
cab(1.012,7.58,.51,3.189,1.791,7,4)
panel(7,-1.624,6.032,1.42,1.931,2.215,1.39,.143)
panel(1,-1.592,7.163,1.417,1.623,.142,1.145)
for j in range(7):panel(2,-1.588,7.263,1.042+j*.135,1.433,.072,.047)
lightbar(-1.66,7.283,2.109,4)
panel(1,0,7.611,-.227,5.74,.43,.48,.108)
for s in [-1,1]:
    panel(4,2.147*s,7.734,-.264,.538,.471,.524,.075)
    lightbar(2.171*s,7.339,.239,3)
    panel(7,2.749*s,5.98,.071,.162,2.41,1.14)
    stencil(2.834*s,6.24,.126,'83',.141)
    hazard(2.799*s,5.962,-.556,2.176,.273)
finish()
begin('freighter_2')
for j in range(3):
    y=-3.102+j*3.059
    m=(7,4,7)[j]
    panel(0,0,y,1.047,5.178,2.882,1.889,.197)
    panel(m,0,y,1.109,5.464,2.791,1.781,.089)
    panel(1,0,y,2.026,5.691,2.963,.169,.064)
    panel(m,0,y,2.14,5.57,2.817,.165,.112)
    for s in [-1,1]:
        panel(8,s*1.303,y,2.239,2.326,2.439,.108,.089)
        for t in [-1,1]:
            panel(1,s*1.283,y+t*.96,2.314,2.358,.091,.081)
            panel(9,s*2.787,y+t*1.317,1.166,.131,.148,1.69)
            panel(5,s*2.84,y+t*1.317,.455,.094,.166,.313)
        ribs(s*2.761,y,1.122,2.439,1.574,5,m)
        panel(1,s*2.835,y,1.274,.067,1.547,.864)
        stencil(s*2.874,y,1.269,'0'+str(3-j),.116)
        row_of_bolts(s*2.799,y,.355,.43,6)
for s in [-1,1]:
    rail(s*2.648,-6.706,-4.882,1.382,.447,5)
    panel(1,s*2.846,5.854,.743,.623,2.802,.098)
    rail(s*3.033,4.54,7.202,.768,.563,5)
    for j in range(4):
        panel(2,s*2.942,4.88,-.573+.312*j,.386,.665,.076)
    for t in [-1,1]:bar(5,(s*3.098,4.88+t*.326,-.592),(s*3.098,4.88+t*.326,.78),.034,n=6)
    reservoir(s*1.31,-5.818,-1.446,.397,1.687,8)
    bar(1,(s*2.107,-5.707,1.379),(s*2.107,-5.707,2.34),.137)
    bar(4,(s*2.107,-5.707,2.122),(s*2.107,-5.707,2.22),.148)
    bar(2,(s*2.107,-5.707,2.29),(s*2.107,-5.707,2.456),.186)
    bar(0,(s*2.107,-5.707,2.449),(s*2.107,-5.707,2.481),.107)
finish()

# Standalone textured files for art review. The in-game links stay unskinned and segmented.
apply_atlas()
fleet=['probe','shuttle','lander','freighter']
for name in fleet:
    bpy.ops.object.select_all(action='DESELECT')
    for stage in range(3):
        col=parts[f'{name}_{stage}']
        col.hide_viewport=False
        col.hide_render=False
        for obj in col.objects:
            obj.select_set(True)
            bpy.context.view_layer.objects.active=obj
    bpy.ops.export_scene.gltf(filepath=str(library/(name+'.glb')),export_format='GLB',use_selection=True,
        export_yup=True,export_cameras=False,export_animations=False)
    for stage in range(3):
        col=parts[f'{name}_{stage}']
        col.hide_viewport=True
        col.hide_render=True
for version,fmt in [('1.20.1',15),('1.21.1',34)]:
    with zipfile.ZipFile(target/f'IA-Foundry-{version}.zip','w',compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':fmt,'description':'IA  |  铸厂  •  轨道工业船队'}},ensure_ascii=False))
        for path in sorted((target/'sections').iterdir()):
            if path.suffix in ('.glb','.png'):
                z.write(path,'assets/immersiveastra/shipyard/'+path.name)
scene.render.engine='CYCLES'
scene.cycles.samples=9
scene.cycles.use_denoising=True
scene.render.resolution_x=1800
scene.render.resolution_y=1200
scene.render.resolution_percentage=100
scene.world=bpy.data.worlds.new('Polar night')
scene.world.color=(.018,.034,.053)
for p,energy,size,color in [((7,9,19),5600,13,(.96,.96,1)),((-12,4,7),3500,8,(.57,.76,1)),((6,-9,9),4200,9,(1,.71,.49)),((16,10,3),3300,11,(.64,.81,.96)),((-4,20,4),3600,11,(.91,.95,1.0))]:
    bpy.ops.object.light_add(type='AREA',location=p)
    light=bpy.context.object
    light.rotation_euler=(-Vector(p)).to_track_quat('-Z','Y').to_euler()
    light.data.energy,light.data.shape,light.data.size,light.data.color=energy,'DISK',size,color
bpy.ops.object.camera_add(location=(18,15,10))
cam=scene.camera=bpy.context.object
cam.rotation_euler=(-Vector(cam.location)).to_track_quat('-Z','Y').to_euler()
cam.data.type='ORTHO'
cam.data.ortho_scale=34
scene.view_settings.view_transform='AgX'
for key,u,v,size,angle in [('probe',-8.55,5.39,1.04,.12),('shuttle',8.4,5.39,1.057,.142),
                          ('lander',-8.55,-5.28,1.30,.19),('freighter',8.45,-5.28,.927,.12)]:
    loc=cam.rotation_euler.to_quaternion()@Vector((u,v,0))
    for stage in range(3):instance(f'{key}_{stage}',loc,spin=angle,scale=(size,size,size))
scene.render.filepath='//foundry.png'
bpy.ops.wm.save_as_mainfile(filepath=str(target/'foundry.blend'),compress=True)
bpy.ops.render.render(write_still=True)
