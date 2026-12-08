"""Original planar Asterion square rocket. Python exports; Blender also saves source.

python tools/build_square_spacecraft_assets.py
blender --background --python tools/build_square_spacecraft_assets.py -- --render
"""
from pathlib import Path
import importlib.util
import json
import math
import sys
from collections import Counter

ROOT = Path(__file__).resolve().parents[1]
ART = ROOT / 'art/spacecraft/square'
OUT = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/spacecraft'
spec = importlib.util.spec_from_file_location('curved_contract', ROOT / 'tools/build_spacecraft_assets.py')
legacy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(legacy)
BOXES, MESHES, POINTS, ANIMATIONS, ENVELOPE = [], [], [], {}, []
COLORS = {'white':(.91,.93,.92,1), 'graphite':(.055,.067,.07,1),
          'steel':(.48,.55,.57,1), 'cabin':(.65,.70,.69,1),
          'seat':(.11,.18,.19,1), 'glass':(.32,.61,.68,.22),
          'amber':(.87,.58,.18,1), 'screen':(.055,.12,.11,1),
          'heatshield':(.12,.13,.13,1), 'cloth':(.88,.9,.87,1),
          'stage1':(.91,.93,.92,1), 'stage2':(.91,.93,.92,1),
          'stage3':(.91,.93,.92,1), 'caution':(.87,.58,.18,1)}
TILES = list(COLORS)


def mc(p):
    return [round(p[0],6),round(p[2]-113,6),round(-p[1],6)]


def direction(p):
    return [p[0],p[2],-p[1]]


def uvrect(material):
    i=TILES.index(material)
    return [(i%4+.008)/4,(i//4+.008)/4,(i%4+.992)/4,(i//4+.992)/4]


def point(name,part,p,d=(0,0,1),**extra):
    POINTS.append(dict(name=name,part=part,position=mc(p),direction=direction(d),**extra))


def box(name,part,c,size,mat='white'):
    p=mc(c); size=[size[0],size[2],size[1]]
    BOXES.append(dict(name=name,part=part,material=mat,uv=uvrect(mat),
                      **{'from':[round(p[i]-size[i]/2,6) for i in range(3)],
                         'to':[round(p[i]+size[i]/2,6) for i in range(3)]}))


def face(name,part,verts,mat='white',normal=None,enclosure=False):
    a,b,c=verts[:3]
    u=[b[i]-a[i] for i in range(3)];v=[c[i]-a[i] for i in range(3)]
    n=[u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]]
    if normal and sum(n[i]*normal[i] for i in range(3))<0:
        verts=list(reversed(verts));n=[-x for x in n]
    length=math.sqrt(sum(x*x for x in n)); n=[x/length for x in n]
    rect=uvrect(mat); uv=[[rect[0],rect[1]],[rect[2],rect[1]],[rect[2],rect[3]],[rect[0],rect[3]]]
    indices=[0,1,2] if len(verts)==3 else [0,1,2,0,2,3]
    MESHES.append(dict(name=name,part=part,material=mat,positions=[mc(p) for p in verts],
                       normals=[direction(n)]*len(verts),uv=uv[:len(verts)],indices=indices))
    if enclosure:
        for i in range(0,len(indices),3):
            ENVELOPE.append([tuple(mc(verts[k])) for k in indices[i:i+3]])


def taper(name,part,z0,z1,r0,r1,mat='white',caps=(True,True)):
    for side in range(4):
        coords=[]
        for x,y,z in [(-r0,-r0,z0),(r0,-r0,z0),(r1,-r1,z1),(-r1,-r1,z1)]:
            for _ in range(side): x,y=-y,x
            coords.append((x,y,z))
        face(name+f'_wall{side}',part,coords,mat)
    if caps[0]:
        face(name+'_base',part,[(-r0,r0,z0),(r0,r0,z0),(r0,-r0,z0),(-r0,-r0,z0)],mat)
    if caps[1]:
        face(name+'_roof',part,[(-r1,-r1,z1),(r1,-r1,z1),(r1,r1,z1),(-r1,r1,z1)],mat)


def engine(name,part,x,y,z,r,h,kind):
    # Eight planar bell sectors, three axial stations, open exhaust and real lip.
    rings=[(r,z),(r*.72,z+h*.46),(r*.25,z+h)]
    for j,((ra,za),(rb,zb)) in enumerate(zip(rings,rings[1:])):
        for k in range(8):
            a,b=k*math.tau/8,(k+1)*math.tau/8
            face(name+f'_bell{j}_{k}',part,[(x+ra*math.cos(a),y+ra*math.sin(a),za),
                (x+ra*math.cos(b),y+ra*math.sin(b),za),(x+rb*math.cos(b),y+rb*math.sin(b),zb),
                (x+rb*math.cos(a),y+rb*math.sin(a),zb)],'steel')
            if j==0:
                face(name+f'_interior{k}',part,[(x+(r-.10)*math.cos(b),y+(r-.10)*math.sin(b),z+.03),
                    (x+(r-.10)*math.cos(a),y+(r-.10)*math.sin(a),z+.03),
                    (x+r*.24*math.cos(a),y+r*.24*math.sin(a),z+h),
                    (x+r*.24*math.cos(b),y+r*.24*math.sin(b),z+h)],'graphite')
                face(name+f'_lip{k}',part,[(x+r*math.cos(b),y+r*math.sin(b),z),
                    (x+r*math.cos(a),y+r*math.sin(a),z),(x+(r-.10)*math.cos(a),y+(r-.10)*math.sin(a),z+.03),
                    (x+(r-.10)*math.cos(b),y+(r-.10)*math.sin(b),z+.03)],'steel')
    box(name+'_pump',part,(x,y,z+h+.28),(.7,.7,.56),'steel')
    box(name+'_gimbal_yoke',part,(x,y,z+h-.03),(r*.78,.24,.22),'graphite')
    box(name+'_turbopump',part,(x+r*.42,y,z+h*.79),(.45,.65,.55),'steel')
    box(name+'_feed_riser',part,(x+r*.62,y,z+h*.52),(.16,.18,h*.47),'steel')
    box(name+'_feed_elbow',part,(x+r*.40,y,z+h*.31),(r*.55,.18,.16),'steel')
    box(name+'_actuator',part,(x-r*.48,y,z+h*.75),(.20,.26,h*.25),'graphite')
    point(name+'_exit',part,(x,y,z),(0,0,-1),radius=r*.85,engine=kind)
    point(name+'_gimbal',part,(x,y,z+h),(0,0,-1),limit_degrees=6)


def rcs(name,part,x,y,z,small=False,jets=None):
    s=.28 if small else .45
    box(name+'_block',part,(x,y,z),(s*2,s*2,s*2),'steel')
    ds=jets if jets is not None else [(1,0,0),(-1,0,0),(0,1,0)] if small else [(1,0,0),(-1,0,0),(0,0,1),(0,0,-1)]
    for k,d in enumerate(ds):
        p=[v+d[i]*s*1.6 for i,v in enumerate((x,y,z))];sz=[s*.7]*3
        sz[next(i for i in range(3) if d[i])]=s*1.4
        box(name+f'_jet{k}',part,p,sz,'graphite')
        point(name+f'_jet{k}',part,p,d,radius=s*.25,engine='cm_rcs' if small else 'sm_rcs')


def structure():
    for part,z0,z1,r,base in [('s1',3.4,40,7,'white'),('interstage12',40,46,7,'graphite'),
            ('s2',49.7,72,7,'white'),('s3',81.1,94,5,'white'),('iu',94,95.2,5,'graphite'),('sm',104.2,110,4,'steel')]:
        taper(part,part,z0,z1,r,r,base,caps=(True,True))
        if part in ['s1','s2','s3']:
            # Closed tank domes and an independent aft thrust deck remain with
            # each separated stage; an open engine bell does not open the tank.
            taper(part+'_forward_bulkhead',part,z1+.015,z1+.72,r*.86,r*.54,'steel')
            box(part+'_aft_pressure_bulkhead',part,(0,0,z0+.24),(r*1.94,r*1.94,.44),'steel')
            for side in (-1,1):
                box(part+f'_aft_thrust_beam{side}',part,(side*r*.46,0,z0-.17),(.28,r*1.85,.32),'graphite')
        for z in [z0+.14,z1-.24]:
            # Square structural collars accent actual stage boundaries.
            for side in range(4):
                c=[0,r+.055,z];sz=[r*2+.18,.13,.20]
                if side%2:c[0],c[1]=c[1],c[0];sz[0],sz[1]=sz[1],sz[0]
                if side>=2:c[0],c[1]=-c[0],-c[1]
                box(part+f'_joint{z}_{side}',part,c,sz,'steel')
        if part in ['s1','s2','s3']:
            for x in [-1,1]:
                box(part+f'_feedline{x}',part,(x*(r+.16),-1,(z0+z1)/2),(.22,.35,z1-z0-.7),'steel')
                for j in range(4):
                    box(part+f'_pipe_clamp{x}_{j}',part,(x*(r+.17),-1,z0+2+(z1-z0-4)*j/3),(.30,.53,.15),'graphite')
            for side in [-1,1]:
                box(part+f'_roll_band{side}',part,(0,side*(r+.025),z1-2),(r*1.5,.06,2.6),'graphite')
                for lane in [-1,1]:
                    box(part+f'_roll_reference{side}_{lane}',part,(lane*r*.66,side*(r+.035),z1-5),(.55,.07,6.1),'graphite')
                y=side*(r+.012);zc=z0+(z1-z0)*.54
                face(part+f'_serial{side}',part,[(-2.1,y,zc-2.1),(2.1,y,zc-2.1),(2.1,y,zc+2.1),(-2.1,y,zc+2.1)],
                     'stage'+part[-1],normal=(0,side,0))
                u,v,s,t=uvrect('stage'+part[-1])
                MESHES[-1]['uv']=[[s,v],[u,v],[u,t],[s,t]] if side>0 else [[u,t],[s,t],[s,v],[u,v]]
            for side in range(4):
                for lane in [-1,1]:
                    c=[lane*r*.64,r+.14,z1-.47];sz=[.65,.30,.68]
                    for _ in range(side):c[0],c[1]=-c[1],c[0];sz[0],sz[1]=sz[1],sz[0]
                    box(part+f'_separation_lock{side}_{lane}',part,c,sz,'graphite')
                    c[2]+=.11;sz[2]=.15
                    box(part+f'_lock_strap{side}_{lane}',part,c,sz,'steel')
            port_z={'s1':6.6,'s2':52.9,'s3':84.3}[part]
            box(part+'_umbilical_recess',part,(r+.025,2.7,port_z),(.06,1.45,1.8),'graphite')
            box(part+'_umbilical_cover',part,(r+.08,2.7,port_z),(.08,1.12,1.4),'steel')
            box(part+'_umbilical_caution',part,(r+.13,2.7,port_z+1.02),(.04,1.45,.22),'caution')
        if part=='sm':
            for side in [-1,1]:
                box('SM_radiator'+str(side),'sm',(side*4.035,0,107.1),(.09,5.4,4.3),'graphite')
    taper('interstage23','interstage23',72,77,7,5)
    for part,z0,z1,r in [('s2',46,49.7,7),('s3',77,81.1,5)]:
        taper(part+'_engine_skirt',part,z0,z1,r,r,'white',caps=(False,False))
    # Continuous shell surrounds the upper-stage engines in the assembled vehicle.
    for part,z,r in [('s1',3.9,7),('s2',49.7,7),('s3',81.1,5)]:
        box(part+'_engine_deck',part,(0,0,z+.3),(r*2-.04,r*2-.04,.35),'graphite')
    for i,(x,y) in enumerate([(0,0),(-3.35,-3.35),(-3.35,3.35),(3.35,-3.35),(3.35,3.35)]):
        engine('S1_ENGINE_'+str(i),'s1',x,y,0,1.6,3.4,'f1')
    for i,(x,y) in enumerate([(0,0),(-3.1,-3.1),(-3.1,3.1),(3.1,-3.1),(3.1,3.1)]):
        engine('S2_ENGINE_'+str(i),'s2',x,y,46.2,1.25,3,'j2')
    engine('S3_ENGINE','s3',0,0,77.1,1.9,3.5,'j2')
    engine('SPS','sm',0,0,100.6,2,3.5,'sps')
    box('SM_antenna_support','sm',(-4.45,0,105.2),(1.1,.18,.18),'steel')
    box('SM_antenna_array','sm',(-5,0,105.2),(.12,1.6,1.2),'graphite')
    point('SM_antenna_hinge','sm',(-4,0,105.2),(0,1,0))
    point('CSM_SLA_separation','sm',(0,0,104.2))
    for i in range(4):
        # Solid triangular fins: geometric planes, never a stair approximation.
        verts=[(6.9,-.18,3.5),(10,-.18,3.5),(6.9,-.18,13),
               (6.9,.18,3.5),(10,.18,3.5),(6.9,.18,13)]
        for _ in range(i):verts=[(-y,x,z) for x,y,z in verts]
        for k,ids in enumerate([(0,2,1),(3,4,5),(0,1,4,3),(1,2,5,4),(2,0,3,5)]):
            face('S1_fin'+str(i)+'_'+str(k),'s1',[verts[k] for k in ids],'graphite')
        part='adapter'+str(i+1)
        verts=[(-5,-5,95.2),(5,-5,95.2),(4,-4,104.2),(-4,-4,104.2)]
        for _ in range(i):verts=[(-y,x,z) for x,y,z in verts]
        inner=[(x*.965,y*.965,z) for x,y,z in verts]
        face(part+'_outer',part,verts)
        face(part+'_inner',part,list(reversed(inner)),'cabin')
        for j in range(4):face(part+'_edge'+str(j),part,[verts[j],inner[j],inner[(j+1)%4],verts[(j+1)%4]],'steel')
        pivot=(0,-5,95.2);axis=(1,0,0);out=(0,-1,0)
        for _ in range(i):pivot=(-pivot[1],pivot[0],pivot[2]);axis=(-axis[1],axis[0],axis[2]);out=(-out[1],out[0],0)
        ANIMATIONS[part]=dict(pivot=mc(pivot),axis=direction(axis),open_degrees=65,deploy_seconds=4,release_direction=direction(out))
        point(part+'_hinge',part,pivot,axis)
        x,y=4.35*math.cos(i*math.pi/2),4.35*math.sin(i*math.pi/2)
        rcs('SM_RCS_Q'+str(i+1),'sm',x,y,108.5)
    # Lower attachment frame belongs to the adapter assembly.
    for y in [-4.85,4.85]:box('adapter_sill'+str(y),'adapter',(0,y,95.3),(10,.3,.3),'graphite')
    for x in [-4.85,4.85]:box('adapter_sill'+str(x)+'X','adapter',(x,0,95.3),(.3,10,.3),'graphite')
    for part,z in [('s1',40),('interstage12',46),('s2',72),('interstage23',77),('s3',94),('adapter',104.2),('sm',110),('les',116)]:
        point(part+'_separation',part,(0,0,z),(0,0,-1))


def cabin():
    # Grid boundaries match five real window apertures and the moving door exactly.
    xs=[-4,-2.5,-1.9,-.65,.65,1.9,2.5,4]
    ys=[-4,-1.65,0,1.65,2.5,4]
    zs=[110.2,111.2,112.72,114.1,114.18,114.55]
    for side in range(4):
        hs=xs if side%2==0 else ys
        for a,b in zip(hs,hs[1:]):
            for za,zb in zip(zs,zs[1:]):
                h=(a+b)/2;z=(za+zb)/2
                window=(side==0 and (-2.5<h<-1.9 or -.65<h<.65 or 1.9<h<2.5) or side in [1,3] and 1.65<h<2.5) and 112.72<z<114.18
                hatch=side==1 and -1.65<h<0 and 111.2<z<114.1
                mat='glass' if window else 'white';part='hatch' if hatch else 'cm'
                def coords(t):
                    return [(a,4-t,za),(a,4-t,zb),(b,4-t,zb),(b,4-t,za)] if side==0 else \
                        [(4-t,a,za),(4-t,b,za),(4-t,b,zb),(4-t,a,zb)] if side==1 else \
                        [(a,-4+t,za),(b,-4+t,za),(b,-4+t,zb),(a,-4+t,zb)] if side==2 else \
                        [(-4+t,a,za),(-4+t,a,zb),(-4+t,b,zb),(-4+t,b,za)]
                outer=coords(0);inner=coords(.22)
                face(f'CM_wall{side}_{a}_{za}',part,outer,mat,enclosure=True)
                if not window:face(f'CM_liner{side}_{a}_{za}',part,list(reversed(inner)),'cabin')
                if window or hatch:
                    aperture_bottom,aperture_top=(111.2,114.1) if hatch else (112.72,114.18)
                    for j in range(4):
                        end=(j+1)%4
                        # Internal grid divisions are not aperture jambs: paired
                        # reveals here overlapped exactly across the window/hatch.
                        if outer[j][2]==outer[end][2] and outer[j][2] not in [aperture_bottom,aperture_top]:
                            continue
                        face(f'CM_reveal{side}_{a}_{za}_{j}',part if hatch else 'cm',
                             [outer[j],inner[j],inner[end],outer[end]],'graphite')
    face('CM_closed_floor','cm',[(-4,-4,110.2),(4,-4,110.2),(4,4,110.2),(-4,4,110.2)],'heatshield',normal=(0,0,-1),enclosure=True)
    # Four large planar roof slopes to the square docking neck.
    for i in range(4):
        verts=[(-4,-4,114.55),(4,-4,114.55),(1,-1,116),(-1,-1,116)]
        for _ in range(i):verts=[(-y,x,z) for x,y,z in verts]
        face('CM_roof'+str(i),'cm',verts,'white',enclosure=True)
        face('CM_ceiling'+str(i),'cm',[(x*.95,y*.95,z-.18) for x,y,z in reversed(verts)],'cabin')
    face('CM_nose_cap','cm',[(-1,-1,116),(1,-1,116),(1,1,116),(-1,1,116)],'steel',enclosure=True)
    # Closed floor and walls are subdivided identically at boundary edges below.
    box('cabin_floor','cabin',(0,0,110.95),(6.2,6.2,.2),'cabin')
    box('hatch_vestibule_floor','cabin',(3.4,-.85,110.95),(1.3,1.7,.2),'cabin')
    for i,x in enumerate([-1.55,0,1.55]):
        for name,c,size,mat in [('cushion',(x,-1.35,111.65),(1.15,1.15,.25),'seat'),
                ('back',(x,-1.87,112.25),(1.15,.22,1.4),'seat'),('head',(x,-1.83,113.05),(.7,.3,.45),'seat'),
                ('support',(x,-1.35,111.3),(.8,.65,.6),'steel'),
                ('panel',(x,1.25,112.55),(1.45,.24,1.2),'cabin'),
                ('display',(x,1.105,112.70),(1.2,.035,.66),'screen')]:
            box(f'seat{i}_{name}','cabin',c,size,mat)
        for side in [-1,1]:
            box(f'seat{i}_arm{side}','cabin',(x+side*.61,-1.35,112.05),(.12,.95,.15),'steel')
            box(f'seat{i}_restraint{side}','cabin',(x+side*.25,-1.71,112.25),(.1,.08,1.2),'amber')
        point('seat_'+str(i),'cabin',(x,-.9,111.83),(0,1,0))
        point('eye_'+str(i),'cabin',(x,-.9,113.45),(0,1,0))
        point('panel_'+str(i),'cabin',(x,1.075,112.7),(0,-1,0),width=1.2,height=.66,
              u_axis=[1,0,0],v_axis=[0,1,0],controls=['attitude','navigation','systems'][i],texture='square_panels.png')
    for x in [-2.75,2.75]:
        box('stowage'+str(x),'cabin',(x,-2.5,112),(.55,.75,1.7),'cabin')
        box('grabrail'+str(x),'cabin',(x,.1,113.8),(.08,1.5,.08),'amber')
    box('DSKY','cabin',(.7,.3,111.98),(.64,.55,.12),'screen')
    box('hatch_handle','hatch',(4.08,-.85,112.7),(.12,.65,.12),'amber')
    ANIMATIONS['hatch']=dict(pivot=mc((4,-1.65,112.65)),axis=[0,1,0],open_degrees=-105)
    for name,p,d in [('hatch_hinge',(4,-1.65,112.65),(0,0,1)),('hatch_interact',(3.15,-.85,112.65),(1,0,0)),
            ('hatch_exit',(4.7,-.85,111.05),(1,0,0)),('cabin_entry',(2.6,-.85,111.05),(-1,0,0))]:
        point(name,'hatch' if name.startswith('hatch') else 'cabin',p,d)
    for i,(sx,sy) in enumerate([(1,1),(-1,1),(-1,-1),(1,-1)]):
        rcs('CM_RCS_Q'+str(i+1),'cm',sx*4.08,sy*4.08,114.30,True,
            jets=[(sx,0,0),(0,sy,0),(0,0,1 if i%2==0 else -1)])
    for i,x in enumerate([-2.2,0,2.2]):point('window_'+str(i),'cm',(x,4,113.5),(0,1,0))
    for side in [-1,1]:point('window_side'+str(side),'cm',(side*4,2.075,113.5),(side,0,0))
    point('CM_nose_jettison','cm',(0,0,115.9))


def escape_recovery():
    def suspension_line(name,part,start,end):
        axis=[end[j]-start[j] for j in range(3)]
        length=math.sqrt(sum(v*v for v in axis));axis=[v/length for v in axis]
        tangent=[axis[2],0,-axis[0]]
        length=math.sqrt(sum(v*v for v in tangent));tangent=[v/length for v in tangent]
        bitangent=[axis[1]*tangent[2]-axis[2]*tangent[1],
                   axis[2]*tangent[0]-axis[0]*tangent[2],axis[0]*tangent[1]-axis[1]*tangent[0]]
        rings=[]
        for p in [start,end]:
            rings.append([tuple(p[j]+.025*(math.cos(k*math.tau/3)*tangent[j]+
                          math.sin(k*math.tau/3)*bitangent[j]) for j in range(3)) for k in range(3)])
        for k in range(3):
            q=(k+1)%3
            face(name+f'_side{k}',part,[rings[0][k],rings[0][q],rings[1][q],rings[1][k]],'steel')
        face(name+'_start',part,list(reversed(rings[0])),'steel')
        face(name+'_end',part,rings[1],'steel')

    for x in [-.75,.75]:
        for y in [-.75,.75]:box(f'LES_leg{x}_{y}','les',(x,y,119),(.17,.17,6),'graphite')
    for z in [116.3,119,121.8]:
        for y in [-.75,.75]:box(f'LES_cross{z}_{y}','les',(0,y,z),(1.7,.14,.14),'steel')
        for x in [-.75,.75]:box(f'LES_crossX{z}_{x}','les',(x,0,z),(.14,1.7,.14),'steel')
    taper('LES_motor','les',122,126.4,.85,.85)
    taper('LES_tip','les',126.4,128,.85,.015)
    for i in range(4):
        a=i*math.pi/2;x,y=math.cos(a),math.sin(a)
        box('LES_nozzle'+str(i),'les',(x,y,122.1),(.4,.4,.6),'graphite')
        point('LES_jet'+str(i),'les',(x,y,121.8),(x*.3,y*.3,-.95),engine='les',radius=.2)
    for part,count,r,z in [('chute_drogue',2,2.2,124),('chute_pilot',3,1.5,131),('chute_main',3,6,141)]:
        for i in range(count):
            x=(i-(count-1)/2)*r*2.4;y=0 if part=='chute_main' else 4
            riser=(0,0,115.5)
            for k in range(8):
                a,b=k*math.tau/8,(k+1)*math.tau/8
                outer=[(x+r*math.cos(a),y+r*math.sin(a),z),
                       (x+r*math.cos(b),y+r*math.sin(b),z),(x,y,z+r*.45)]
                inner=[(px,py,pz-.035) for px,py,pz in outer]
                face(part+f'_{i}_{k}',part,outer,'cloth')
                face(part+f'_{i}_{k}_lining',part,list(reversed(inner)),'cloth')
                face(part+f'_{i}_{k}_hem',part,[outer[1],outer[0],inner[0],inner[1]],'cloth')
                if k%2==0:
                    suspension_line(part+f'_line{i}_{k//2}',part,riser,inner[0])
            point(part+f'_{i}_riser',part,riser,canopy=mc((x,y,z)),reefed_scale=.25)
    for x in [-3,3]:box('recovery_float'+str(x),'recovery',(x,0,110.7),(1.3,4,1.3),'amber')
    box('recovery_beacon','recovery',(0,0,117),(.3,.3,1),'amber')
    point('recovery_lift','recovery',(0,0,116))


def textures():
    n=1024;tile=256;pixels=bytearray([255,255,255,255]*(n*n))
    for i,(mat,col) in enumerate(COLORS.items()):
        ox=i%4*tile;oy=i//4*tile
        for y in range(tile):
            for x in range(tile):
                # Purposeful panel seams, double rivet rows and a small service panel.
                shade=-.17 if x in [5,250] or y in [5,250,128] else 0
                if (x in [12,243] and y%32 in [7,8]) or (y in [12,243] and x%32 in [7,8]):shade=-.26
                if mat in ['steel','graphite'] and 32<x<224 and 32<y<224 and x%12<2:shade-=.07
                if mat=='white' and 172<x<231 and 151<y<217:
                    if x in [173,230] or y in [152,216]:shade=-.3
                rgb=[max(0,min(255,round((c+shade)*255))) for c in col[:3]]
                index=((oy+y)*n+ox+x)*4;pixels[index:index+4]=bytes(rgb+[255])
    glyphs={
        'A':['01110','10001','10001','11111','10001','10001','10001'],
        'S':['01111','10000','10000','01110','00001','00001','11110'],
        'T':['11111','00100','00100','00100','00100','00100','00100'],
        'E':['11111','10000','10000','11110','10000','10000','11111'],
        'R':['11110','10001','10001','11110','10100','10010','10001'],
        'I':['11111','00100','00100','00100','00100','00100','11111'],
        'O':['01110','10001','10001','10001','10001','10001','01110'],
        'N':['10001','11001','11001','10101','10011','10011','10001'],
        '0':['01110','10001','10011','10101','11001','10001','01110'],
        '1':['00100','01100','00100','00100','00100','00100','01110'],
        '2':['01110','10001','00001','00010','00100','01000','11111'],
        '3':['11110','00001','00001','01110','00001','00001','11110'],
        '-':['00000','00000','00000','11111','00000','00000','00000']}
    def stencil(mat,text,y,scale):
        k=TILES.index(mat);ox=k%4*tile;oy=k//4*tile
        x0=(tile-(len(text)*6-1)*scale)//2
        for j,char in enumerate(text):
            for gy,row in enumerate(glyphs[char]):
                for gx,bit in enumerate(row):
                    if bit!='1':continue
                    for dy in range(scale):
                        for dx in range(scale):
                            index=((oy+y+gy*scale+dy)*n+ox+x0+(j*6+gx)*scale+dx)*4
                            pixels[index:index+4]=bytes([26,34,36,255])
    for stage in range(1,4):
        stencil('stage'+str(stage),'ASTERION',62,4)
        stencil('stage'+str(stage),'S-0'+str(stage),112,7)
    k=TILES.index('caution');ox=k%4*tile;oy=k//4*tile
    for y in range(tile):
        for x in range(tile):
            if (x+y)//24%2==0:
                index=((oy+y)*n+ox+x)*4;pixels[index:index+4]=bytes([26,34,36,255])
    legacy.png(OUT/'square_atlas.png',n,n,pixels)
    # Separate screen texture stays unobtrusive behind live runtime typography.
    px=bytearray([9,24,22,255]*(768*256))
    for y in range(256):
        for x in range(768):
            if y in [7,248] or x%256 in [7,248]:
                idx=(y*768+x)*4;px[idx:idx+4]=bytes([91,125,117,255])
    legacy.png(OUT/'square_panels.png',768,256,px)


def export():
    ART.mkdir(parents=True,exist_ok=True);OUT.mkdir(parents=True,exist_ok=True)
    structure();cabin();escape_recovery();textures()
    materials={key:dict(color=[1,1,1,col[3]],texture='immersiveastra:spacecraft/square_atlas.png') for key,col in COLORS.items()}
    materials['screen']['texture']='immersiveastra:spacecraft/square_panels.png'
    for b in BOXES:
        if b['material']=='screen':b['uv']=[0,0,1,1]
    ship=dict(schema_version=1,name='Asterion Square 128',units='blocks',
        coordinates='Minecraft local X,Y,Z; Blender X,Z,-Y',anchor_blender=[0,0,113],
        materials=materials,texture='immersiveastra:spacecraft/square_atlas.png',boxes=BOXES,meshes=MESHES,
        hardpoints=POINTS,default_hidden=['chute_drogue','chute_pilot','chute_main','recovery'],
        dimensions=dict(height=128,base_width=14,base_depth=14,command_module_width=8),
        cabin=dict(bounds=[[-2.7,-1.9,-2.7],[2.7,1.3,2.7]],floor_y=-1.95,eye=[0,.45,.9],seat=[0,-1.17,.9],
            hatch_side='+X',exit=[4.7,-1.95,.85],safe_corridor=[[-2.35,-1.95,-.7],[3.45,-.5,1.45]]),
        animations=dict(ANIMATIONS,adapter=dict(petals=4,panel_parts=['adapter1','adapter2','adapter3','adapter4'],
            lower_collar_part='adapter',sequence=['s3_cutoff','ullage_coast','panels_open','panels_release','csm_separate']),
            parachutes=dict(reefed_scale=.25,main_count=3,drogue_count=2,pilot_count=3)))
    counts=Counter()
    for b in BOXES:counts[b['part']]+=12
    for m in MESHES:counts[m['part']]+=len(m['indices'])//3
    flight=sum(v for k,v in counts.items() if k not in ship['default_hidden'])
    assert sum(counts.values())<=8000,counts
    # Welded boundary test splits long coplanar boundary edges at all collinear vertices.
    vertices=set(p for tri in ENVELOPE for p in tri);edges=Counter()
    for tri in ENVELOPE:
        for a,b in zip(tri,tri[1:]+tri[:1]):
            d=[b[i]-a[i] for i in range(3)];length=sum(x*x for x in d)
            splits=[]
            for p in vertices:
                t=sum((p[i]-a[i])*d[i] for i in range(3))/length
                if -.000001<=t<=1.000001 and sum((a[i]+d[i]*t-p[i])**2 for i in range(3))<1e-10:splits.append((t,p))
            splits.sort()
            for (_,p),(_,q) in zip(splits,splits[1:]):edges[tuple(sorted((p,q)))]+=1
    bad=sum(v!=2 for v in edges.values())
    assert bad==0,('pressure boundary edges',bad)
    validation=dict(method='Welded exterior triangle boundary with collinear edge subdivision; closed hatch and five real glass apertures included',
        triangles=len(ENVELOPE),edges=len(edges),open_or_nonmanifold_edges=bad,glass_panes=5,
        runtime_collision_and_camera='Unverified; authored corridor and seat/eye/panel interfaces preserved')
    (OUT/'saturn_square.json').write_text(json.dumps(ship,separators=(',',':'))+'\n',encoding='utf-8')
    manifest=dict(design='Original four-wall square architecture; planar transitions and triangular fins',
        runtime_json='saturn_square.json',blender_source='asterion_square.blend',textures=['square_atlas.png','square_panels.png'],
        boxes=len(BOXES),meshes=len(MESHES),triangles_by_part=dict(counts),
        mesh_triangles=sum(len(m['indices'])//3 for m in MESHES),box_triangles=len(BOXES)*12,
        assembled_flight_triangles=flight,all_exported_triangles=sum(counts.values()),
        hidden_recovery_triangles=sum(counts.values())-flight,hardpoint_count=len(POINTS),
        transform='Blender (x,y,z) -> runtime (x,z-113,-y)',capsule_enclosure=validation,
        verification='Geometry and interface checks only; no game performance or runtime claims')
    (ART/'asset_manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8')
    (ART/'capsule_enclosure_validation.json').write_text(json.dumps(validation,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(manifest,indent=2));return ship


def blender_source(ship):
    import bpy
    from mathutils import Vector, Quaternion
    scene=bpy.data.scenes.new('ASTERION_SQUARE_MASTER')
    if bpy.context.window:bpy.context.window.scene=scene
    scene['generator']='tools/build_square_spacecraft_assets.py'
    root=bpy.data.objects.new('SQUARE_ROCKET_ROOT_Z113',None);scene.collection.objects.link(root);root.location=(0,0,113)
    mats={}
    for name,col in COLORS.items():
        mat=bpy.data.materials.new('SQUARE_'+name);mat.diffuse_color=col;mat.use_nodes=True
        bs=mat.node_tree.nodes.get('Principled BSDF');bs.inputs['Base Color'].default_value=col
        bs.inputs['Metallic'].default_value=.55 if name=='steel' else .05
        bs.inputs['Roughness'].default_value=.48 if name=='steel' else .72
        bs.inputs['Alpha'].default_value=col[3]
        tex=mat.node_tree.nodes.new('ShaderNodeTexImage');tex.image=bpy.data.images.load(str(OUT/('square_panels.png' if name=='screen' else 'square_atlas.png')),check_existing=True)
        tex.image.pack();tex.interpolation='Closest';mat.node_tree.links.new(tex.outputs['Color'],bs.inputs['Base Color'])
        if name=='glass':
            bs.inputs['Transmission Weight'].default_value=.65
            mat.surface_render_method='DITHERED'
        mats[name]=mat
    groups={};objects=[]
    def add(item,vertices,faces,uvs):
        part=item['part']
        if part not in groups:
            col=bpy.data.collections.new(part.upper());scene.collection.children.link(col)
            pivot=bpy.data.objects.new(part.upper()+'_PIVOT',None);col.objects.link(pivot);pivot.parent=root
            groups[part]=(col,pivot)
        col,pivot=groups[part];mesh=bpy.data.meshes.new(item['name']);mesh.from_pydata(vertices,[],faces);mesh.materials.append(mats[item['material']])
        layer=mesh.uv_layers.new(name='square_atlas')
        for poly in mesh.polygons:
            for li in poly.loop_indices:
                uv=uvs[mesh.loops[li].vertex_index] if len(uvs)==len(vertices) else uvs[poly.loop_indices[:].index(li)]
                layer.data[li].uv=(uv[0],1-uv[1])
        obj=bpy.data.objects.new(item['name'],mesh);col.objects.link(obj);obj.parent=pivot;obj['part_id']=part
        obj.hide_render=part in ship['default_hidden']
        if obj.hide_render:obj.hide_set(True)
        objects.append(obj)
    corners=[(0,0,0),(1,0,0),(1,1,0),(0,1,0),(0,0,1),(1,0,1),(1,1,1),(0,1,1)]
    faces=[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)]
    for b in BOXES:
        a,z=b['from'],b['to'];lo=(a[0],-z[2],a[1]);hi=(z[0],-a[2],z[1])
        verts=[tuple(lo[j]+(hi[j]-lo[j])*v[j] for j in range(3)) for v in corners]
        u,v,s,t=b['uv'];add(b,verts,faces,[(u,t),(s,t),(s,v),(u,v)])
    for m in MESHES:
        add(m,[(p[0],-p[2],p[1]) for p in m['positions']],
            [m['indices'][i:i+3] for i in range(0,len(m['indices']),3)],m['uv'])
    hp=bpy.data.collections.new('HARDPOINTS');scene.collection.children.link(hp)
    for p in POINTS:
        obj=bpy.data.objects.new(p['name'],None);hp.objects.link(obj);obj.parent=root
        x,z,y=p['position'];obj.location=(x,-y,z);obj.empty_display_size=.18;obj['metadata']=json.dumps(p)
    for part,(col,pivot) in groups.items():
        z_origin=dict(s1=40,interstage12=46,s2=72,interstage23=77,s3=94,iu=95,
                      adapter=95.2,sm=110,cm=113,cabin=113,les=116).get(part,113)
        origin=Vector((0,0,z_origin-113))
        if part in ANIMATIONS:
            p=ANIMATIONS[part]['pivot'];origin=Vector((p[0],-p[2],p[1]))
        pivot.location=origin
        for ob in col.objects:
            if ob.parent==pivot:ob.location=-origin
        pivot.keyframe_insert(data_path='location',frame=1)
        pivot.keyframe_insert(data_path='location',frame=45)
        pivot.location.x+= {'s1':-24,'interstage12':-15,'s2':-7,'interstage23':0,'s3':8,'iu':8,'adapter':16,
                          'adapter1':16,'adapter2':16,'adapter3':16,'adapter4':16,'sm':24,'cm':33,'cabin':33,'hatch':33,'les':42}.get(part,0)
        pivot.keyframe_insert(data_path='location',frame=100)
        if part in ANIMATIONS:
            animation=ANIMATIONS[part];pivot['runtime_animation']=json.dumps(animation)
            pivot.rotation_mode='QUATERNION';pivot.rotation_quaternion=Quaternion()
            pivot.keyframe_insert(data_path='rotation_quaternion',frame=1)
            axis=animation['axis'];axis=Vector((axis[0],-axis[2],axis[1]))
            pivot.rotation_quaternion=Quaternion(axis,math.radians(animation['open_degrees']))
            pivot.keyframe_insert(data_path='rotation_quaternion',frame=45)
            pivot.rotation_quaternion=Quaternion();pivot.keyframe_insert(data_path='rotation_quaternion',frame=100)
    scene.frame_end=100;scene.frame_set(1)
    world=bpy.data.worlds.new('SQUARE_REVIEW_WORLD');scene.world=world;world.use_nodes=True
    world.node_tree.nodes['Background'].inputs['Color'].default_value=(.13,.16,.17,1)
    world.node_tree.nodes['Background'].inputs['Strength'].default_value=.6
    review=bpy.data.collections.new('REVIEW');scene.collection.children.link(review)
    for name,loc,power,size in [('key',(40,35,100),250000,60),('fill',(-40,-20,75),180000,60),('engine_fill',(0,0,-12),30000,14)]:
        d=bpy.data.lights.new(name,'AREA');d.energy=power;d.shape='DISK';d.size=size
        ob=bpy.data.objects.new(name,d);review.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector((0,0,64))-ob.location).to_track_quat('-Z','Y').to_euler()
    d=bpy.data.lights.new('sun','SUN');d.energy=2;ob=bpy.data.objects.new('sun',d);review.objects.link(ob);ob.rotation_euler=(.4,-.5,-.3)
    lamp=bpy.data.lights.new('cabin_light','POINT');lamp.energy=160;ob=bpy.data.objects.new('cabin_light',lamp);review.objects.link(ob);ob.location=(0,0,113.6)
    cameras={}
    def camera(name,loc,target,scale):
        d=bpy.data.cameras.new(name);d.type='ORTHO';d.ortho_scale=scale
        ob=bpy.data.objects.new(name,d);review.objects.link(ob);ob.location=loc
        ob.rotation_euler=(Vector(target)-ob.location).to_track_quat('-Z','Y').to_euler();cameras[name]=ob
    camera('assembly_three_quarter',(140,180,110),(0,0,64),143)
    camera('engine_cluster',(22,28,-21),(0,0,3),27)
    camera('stage_detail',(30,38,31),(0,0,26),23)
    camera('csm',(20,25,121),(0,0,111),23)
    camera('cabin',(0,.25,113.5),(0,3,113),7)
    cameras['cabin'].data.type='PERSP';cameras['cabin'].data.lens=20
    cameras['cabin'].data.clip_start=.05
    cameras['cabin'].location=(0,-.9,113.45)
    cameras['cabin'].rotation_euler=(Vector((0,4,112.95))-cameras['cabin'].location).to_track_quat('-Z','Y').to_euler()
    camera('exploded',(150,220,100),(8,0,64),153)
    scene.camera=cameras['assembly_three_quarter'];scene.render.resolution_x=900;scene.render.resolution_y=1100;scene.render.resolution_percentage=100
    scene.render.engine='CYCLES';scene.cycles.device='CPU';scene.cycles.samples=12
    scene.view_settings.view_transform='AgX';scene.render.image_settings.file_format='PNG'
    # A useful first viewport in the saved source, with the full square silhouette visible.
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type=='VIEW_3D':
                area.spaces.active.region_3d.view_distance=150
                area.spaces.active.region_3d.view_location=(0,0,64)
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'asterion_square.blend'))
    if '--render' in sys.argv:
        requested=sys.argv[sys.argv.index('--views')+1].split(',') if '--views' in sys.argv else list(cameras)
        for name in requested:
            scene.frame_set(100 if name=='exploded' else 1);scene.camera=cameras[name]
            scene.render.filepath=str(ART/(name+'.png'));bpy.ops.render.render(write_still=True)
        scene.frame_set(1);scene.camera=cameras['assembly_three_quarter']


if __name__=='__main__':
    ship=export()
    try:import bpy
    except ImportError:pass
    else:blender_source(ship)
