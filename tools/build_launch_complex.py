"""Build the native launch-site meshes and Assimp collision sources from one geometry.

Run with Python for game assets, or Blender --background --python this_file -- --blend.
MC coordinates are metres, Y up. Collision pieces are rebased to Assimp's bounded grids.
"""
from pathlib import Path
import json
import math
import shutil
import sys

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'forge-1.20.1-47.4.29-mdk/src/main/resources'
ASSETS = RES / 'assets/immersiveastra/spacecraft/native'
DATA = RES / 'data/immersiveastra'
PARTS = {}
MATERIALS = {'concrete': (.31, .34, .35, 1), 'steel': (.52, .57, .58, 1),
             'tower': (.58, .21, .12, 1), 'dark': (.065, .08, .085, 1),
             'safety': (.92, .63, .16, 1), 'white': (.84, .86, .83, 1),
             'glass': (.35, .63, .67, .3), 'panel': (.12, .22, .24, 1),
             'frame': (.19,.23,.25,1), 'oxygen': (.55,.73,.77,1),
             'fuel': (.65,.49,.27,1), 'water': (.27,.43,.46,1),
             'refractory': (.35,.33,.31,1)}


def box(part, name, lo, hi, material='steel'):
    x, y, z = lo
    X, Y, Z = hi
    vertices = [(x,y,z),(X,y,z),(X,Y,z),(x,Y,z),
                (x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z)]
    faces = [(0,3,2,1),(4,5,6,7),(0,4,7,3),(1,2,6,5),(0,1,5,4),(3,7,6,2)]
    PARTS.setdefault(part, []).append((name, material, vertices, faces, None))


def rail(part, name, a, b, width=.16, material='steel'):
    # A square-section beam, including inclined tower bracing.
    d = [b[i]-a[i] for i in range(3)]
    length = math.sqrt(sum(v*v for v in d))
    d = [v/length for v in d]
    t = [0,0,1] if abs(d[2]) < .9 else [0,1,0]
    u = [d[1]*t[2]-d[2]*t[1], d[2]*t[0]-d[0]*t[2], d[0]*t[1]-d[1]*t[0]]
    size = math.sqrt(sum(v*v for v in u))
    u = [v/size*width/2 for v in u]
    v = [d[1]*u[2]-d[2]*u[1], d[2]*u[0]-d[0]*u[2], d[0]*u[1]-d[1]*u[0]]
    points = [tuple(p[i]+s*u[i]+r*v[i] for i in range(3))
              for p in (a,b) for s,r in ((-1,-1),(1,-1),(1,1),(-1,1))]
    faces = [(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)]
    PARTS.setdefault(part, []).append((name, material, points, faces, None))


def site():
    # Solid launch mount with a rear-facing exhaust trench. The front GT wall has
    # seven real apertures; blocks and inventories remain at their original cells.
    box('site_base','west_mass',(-32,0,-28),(-10,7.5,28),'concrete')
    box('site_base','east_mass',(10,0,-28),(32,7.5,28),'concrete')
    box('site_base','front_mass',(-10,0,-26),(10,7.5,-10),'concrete')
    box('site_base','front_lower',(-10,0,-28),(10,5.8,-26),'concrete')
    box('site_base','front_header',(-10,7.15,-28),(10,8,-26),'frame')
    ports=[-6.5,-4.5,-2.5,-.5,1.5,3.5,5.5]
    edge=-10
    for x in ports:
        box('site_base',f'interface_pier_{x}',(edge,5.8,-28),(x-.57,7.15,-26),'frame')
        box('site_base',f'interface_back_{x}',(x-.57,5.8,-26.85),(x+.57,7.15,-26),'frame')
        box('site_base',f'interface_sill_{x}',(x-.59,5.7,-28.04),(x+.59,5.98,-26.8),'steel')
        box('site_base',f'interface_brow_{x}',(x-.59,7.02,-28.04),(x+.59,7.3,-26.8),'steel')
        edge=x+.57
    box('site_base','interface_last_pier',(edge,5.8,-28),(10,7.15,-26),'frame')
    box('site_base','interface_catwalk',(-16,5.2,-32),(10,5.5,-28),'steel')
    for step in range(16):
        z=-43+step
        box('site_base',f'access_step_{step}',(-16,0,z),(-12,(step+1)*.5,z+1),'concrete')
    rail('site_base','access_handhold',(-16.2,1.2,-43),(-16.2,9.2,-27),.1,'safety')
    rail('site_base','interface_outer_rail',(-11.5,6.7,-31.7),(9.8,6.7,-31.7),.1,'safety')
    for x in range(-10,11,4):
        rail('site_base',f'catwalk_post_{x}',(x,5.5,-31.7),(x,6.7,-31.7),.1,'frame')
    for side in (-1,1):
        lo,hi=sorted((side*10,side*32))
        box('site_base',f'deck_{side}',(lo,7.5,-28),(hi,8,28),'steel')
        box('site_base',f'edge_beam_{side}',(lo,1,-28),(hi,1.45,28),'frame')
        box('site_base',f'trench_cheek_{side}',(side*10-.3,0,-10),(side*10+.3,8.3,28),'refractory')
        for z in range(-24,28,8):
            x=side*31.8
            box('site_base',f'buttress_{side}_{z}',(x-.2,0,z-.3),(x+.2,7.8,z+.3),'frame')
        for z in (-25,-9,7,23):
            for lane in (14,22,30):
                x=side*lane
                box('site_base',f'deck_plate_{x}_{z}',(x-2.8,8.002,z-2.8),(x+2.8,8.025,z+2.8),'concrete')
    box('site_base','foredeck',(-10,7.5,-28),(10,8,-10),'steel')
    # Closed wedge diverts the engine jet aft instead of into a flat sealed floor.
    points=[(-9.7,0,-9),(9.7,0,-9),(-9.7,6,-9),(9.7,6,-9),
            (-9.7,0,27),(9.7,0,27),(-9.7,.7,27),(9.7,.7,27)]
    faces=[(2,3,1,0),(5,7,6,4),(4,6,2,0),(3,7,5,1),(1,5,4,0),(6,7,3,2)]
    PARTS.setdefault('site_base',[]).append(('closed_flame_deflector','refractory',points,faces,None))
    for z in range(-7,27,3):
        y=6-(z+9)*5.3/36
        rail('site_base',f'deflector_plate_joint_{z}',(-9.6,y+.025,z),(9.6,y+.025,z),.065,'steel')
    for z in (-26,26):
        for x0,x1 in ((-31,-10.5),(10.5,31)) if z>0 else ((-31,31),):
            rail('site_base',f'perimeter_{z}_{x0}',(x0,9.2,z),(x1,9.2,z),.10,'safety')
            for x in range(int(x0),int(x1),4):
                rail('site_base',f'perimeter_post_{z}_{x}',(x,8,z),(x,9.2,z),.08,'frame')
    # Low-level pipes reach the wall interfaces and feed the tower risers.
    for x,mat in [(-4.5,'fuel'),(-2.5,'oxygen'),(5.5,'water')]:
        pipe('site_services','wall_feed_'+mat,[(x,6.5,-26),(x,4.1,-24),(14,4.1,-24),(14,9.1,-24),(26,9.1,-24),(26,9.1,-4)],.23,mat)
        flange('site_services','feed_valve_'+mat,(14,9.1,-22),(0,0,1),.42,mat)
    for x in (-10.6,10.6):
        pipe('site_services',f'deluge_{x}',[(x,1,27),(x,7,-8),(x,8.5,-8),(x,8.5,25)],.3,'water')
        for z in (-6,0,6,12,18,24):
            pipe('site_services',f'spray_{x}_{z}',[(x,8.5,z),(x*.91,8.5,z)],.12,'steel')
    for x in (-28,28):
        box('site_services',f'valve_cabinet_{x}',(x-1.2,8,-22),(x+1.2,10.4,-20),'white')
        box('site_services',f'cabinet_face_{x}',(x-1,8.3,-22.04),(x+1,10.1,-21.98),'panel')
    # The tower is divided into independent <=32m collision sections.
    for section in range(4):
        part=f'tower_{section}'
        bottom=8+section*32
        top=min(136,bottom+32)
        for x in (18.1,27.5):
            for z in (-4.3,6.3):
                box(part,f'box_column_{x}_{z}',(x-.42,bottom,z-.42),(x+.42,top,z+.42),'frame')
                box(part,f'column_flange_{x}_{z}',(x-.58,bottom,z-.58),(x+.58,bottom+.23,z+.58),'steel')
        for y in range(int(bottom),int(top),8):
            box(part,f'service_backing_{y}',(27.1,y+.25,-4),(27.35,min(y+7.8,top),6),'white')
            for z in (-4.3,6.3):
                rail(part,f'brace_{y}_{z}',(18.1,y,z),(27.5,min(y+8,top),z),.22,'steel')
                rail(part,f'crossbeam_{y}_{z}',(18.1,y,z),(27.5,y,z),.36,'frame')
            box(part,f'cable_tray_{y}',(25.8,y,-3.8),(26.65,min(y+7.95,top),-3.5),'dark')
            box(part,f'cabinet_{y}',(24.5,y+1,-3.35),(26.7,y+3.5,-2.15),'steel')
            box(part,f'cabinet_louvre_{y}',(24.45,y+1.3,-3.1),(24.5,y+3.2,-2.4),'panel')
        for y in range(int(bottom),int(top),16):
            if y==120:continue
            for name,lo,hi in [('front',(17.6,y-.22,-4.8),(28,y,0)),
                               ('back',(17.6,y-.22,4),(28,y,6.8)),
                               ('left',(17.6,y-.22,0),(20.1,y,4)),
                               ('right',(24,y-.22,0),(28,y,4))]:
                box(part,f'floor_{name}_{y}',lo,hi,'steel')
            for z in (-4.65,6.65):
                rail(part,f'balcony_rail_{y}_{z}',(17.7,y+1.2,z),(27.9,y+1.2,z),.09,'safety')
        for z,mat in [(-2.9,'oxygen'),(-2.05,'fuel'),(-1.2,'water')]:
            pipe(part,'tower_riser_'+mat,[(25.2,bottom,z),(25.2,top,z)],.20,mat)
            flange(part,'tower_coupling_'+mat,(25.2,bottom+.7,z),(0,1,0),.31,'steel')
        # Three shaft walls, open at the access side; no solid-filled cabin volume.
        box(part,'shaft_rear',(23.8,bottom,.1),(24,top,3.9),'white')
        for z in (0,3.85):
            box(part,f'shaft_window_{z}',(20.1,bottom,z),(24,top,z+.12),'glass')
            for x in (20.1,23.85):
                box(part,f'window_frame_{z}_{x}',(x,bottom,z),(x+.15,top,z+.16),'frame')
            for y in range(int(bottom),int(top),4):
                box(part,f'window_mullion_{z}_{y}',(20.1,y,z),(24,y+.1,z+.16),'frame')
        for z in (.35,3.65):
            box(part,f'guide_{z}',(23.55,bottom,z),(23.7,top,z+.12),'dark')
    # Upper landing is a ring around the shaft, not a slab blocking the elevator.
    for name,lo,hi in [('left',(18.3,118.9,-1.3),(20.1,119.15,5.3)),
                       ('right',(24,118.9,-1.3),(25.7,119.15,5.3)),
                       ('front',(20.1,118.9,-1.3),(24,119.15,0)),
                       ('back',(20.1,118.9,4),(24,119.15,5.3))]:
        box('landing',name,lo,hi)
    for z in (-1.2,5.2):
        rail('landing',f'edge_{z}',(18.4,120.4,z),(25.6,120.4,z),.12,'safety')
        for x in (18.5,22,25.5):
            rail('landing',f'post_{x}_{z}',(x,119.15,z),(x,120.4,z),.12,'safety')
    # The bridge translates +X into the tower when stowed.
    box('bridge','walkway',(4.6,118.93,.25),(20.2,119.15,3.75),'steel')
    for z in (.3,3.7):
        rail('bridge',f'handrail_{z}',(4.7,120.3,z),(20.1,120.3,z),.12,'safety')
        for x in (4.8,8,12,16,20):
            rail('bridge',f'post_{x}_{z}',(x,119.15,z),(x,120.3,z),.12,'steel')
    # The lift is authored at local zero floor height and moved as one component.
    box('lift','floor',(20.2,-.25,.2),(23.65,0,3.8),'steel')
    box('lift','roof',(20.2,2.7,.2),(23.65,2.88,3.8),'white')
    box('lift','back',(23.45,0,.2),(23.65,2.7,3.8),'white')
    box('lift','control_panel',(23.25,.8,1.2),(23.48,1.5,1.8),'steel')
    box('lift','control_light',(23.23,1.25,1.4),(23.26,1.4,1.6),'safety')
    box('lift_door','safety_gate',(20.15,0,.2),(20.3,2.7,3.8),'safety')
    for z in (.2,3.65):
        box('lift',f'wall_{z}',(20.2,0,z),(23.45,1.05,z+.15),'steel')
        box('lift',f'observation_window_{z}',(20.2,1.05,z+.03),(23.45,2.6,z+.09),'glass')
        rail('lift',f'grab_{z}',(20.2,1.25,z+.05),(23.5,1.25,z+.05),.10,'safety')
    # Small visible call stations, with independently pickable control entities.
    for part,y in [('controls_lower',8.25),('controls_upper',119.15)]:
        box(part,'station',(19.5,y,4.1),(20.05,y+1.1,4.6),'dark')
        box(part,'screen',(19.45,y+.45,4.16),(19.5,y+.95,4.54),'panel')
        for z in (4.2,4.42):
            box(part,f'button_{z}',(19.4,y+.18,z),(19.48,y+.32,z+.1),'safety')
    # Four thrust-bearing shoes and pivoting release arms. Only the latch moves.
    for i,(sx,sz) in enumerate([(-1,-1),(-1,1),(1,-1),(1,1)]):
        x,z=sx*10.2,sz*6.3
        box('clamps',f'pedestal_{i}',(x-1.1,2,z-1.2),(x+1.1,9.2,z+1.2),'frame')
        box('clamps',f'base_flange_{i}',(x-1.5,7.8,z-1.55),(x+1.5,8.15,z+1.55),'steel')
        part='hold_down_'+str(i)
        rail(part,'bearing_arm',(x,9,z),(sx*7.1,12.2,z),.65,'steel')
        rail(part,'hydraulic_ram',(sx*11,8.6,z+.4),(sx*8.4,11.6,z+.4),.32,'dark')
        pipe(part,'pivot_pin',[(x,9,z-.85),(x,9,z+.85)],.38,'steel')
        box(part,'release_jaw',(sx*7.1-.45,11.75,z-.6),(sx*7.1+.45,12.5,z+.6),'frame')
        flange(part,'split_release_bolt',(sx*7.1,12.7,z),(0,1,0),.3,'safety')
    for i,(height,radius) in enumerate([(14.7,7.2),(61,7.2),(92.4,5.2),(115.3,4.2)]):
        # A fixed bracket reaches the actual tower column and feeds the pivot.
        box('site_services',f'arm_bracket_{i}',(17.65,height-.65,-4.65),(19.15,height+.65,-2.35),'frame')
        pipe('site_services',f'arm_fixed_feed_{i}',[(25.2,height,-2.9),(25.2,height,-2.7),(18.5,height,-2.7)],.2,'oxygen')
        pipe('site_services',f'arm_pivot_{i}',[(18.5,height-1,-2.7),(18.5,height+1,-2.7)],.45,'steel')
        part='umbilical_'+str(i)
        box(part,'swing_arm',(radius+.1,height-.35,-3.1),(18.55,height+.35,-2.3),'steel')
        box(part,'supply_marking',(radius+.1,height+.36,-2.95),(18.4,height+.4,-2.45),'oxygen')
        box(part,'disconnect_head',(radius-.1,height-.6,-3.25),(radius+.65,height+.6,-2.15),'white')


def pipe(part,name,path,radius,material='steel',sides=10):
    for segment,(a,b) in enumerate(zip(path,path[1:])):
        d=[b[i]-a[i] for i in range(3)];length=math.sqrt(sum(v*v for v in d))
        if length<1e-6:continue
        d=[v/length for v in d];ref=(0,1,0) if abs(d[1])<.9 else (0,0,1)
        u=[d[1]*ref[2]-d[2]*ref[1],d[2]*ref[0]-d[0]*ref[2],d[0]*ref[1]-d[1]*ref[0]]
        ul=math.sqrt(sum(v*v for v in u));u=[v/ul for v in u]
        v=[d[1]*u[2]-d[2]*u[1],d[2]*u[0]-d[0]*u[2],d[0]*u[1]-d[1]*u[0]]
        points=[tuple(p[k]+radius*(math.cos(j*math.tau/sides)*u[k]+math.sin(j*math.tau/sides)*v[k]) for k in range(3)) for p in (a,b) for j in range(sides)]
        faces=[tuple(reversed(range(sides))),tuple(range(sides,sides*2))]
        faces += [(j,(j+1)%sides,(j+1)%sides+sides,j+sides) for j in range(sides)]
        PARTS.setdefault(part,[]).append((name+'_'+str(segment),material,points,faces,None))


def flange(part,name,center,axis,radius,material='steel'):
    ends=[tuple(center[k]+axis[k]*sign*.12 for k in range(3)) for sign in (-1,1)]
    pipe(part,name,ends,radius,material,12)


def rocket():
    source=json.loads((ASSETS.parent/'saturn_square.json').read_text('utf-8'))
    for name,definition in source['materials'].items():
        MATERIALS['rocket_'+name]=tuple(definition['color'])
    for i,item in enumerate(source.get('boxes',[])):
        box('rocket_'+item['part'],item.get('name',str(i)),item['from'],item['to'],'rocket_'+item['material'])
        if item.get('uv'):
            PARTS['rocket_'+item['part']][-1]=(*PARTS['rocket_'+item['part']][-1][:4],item['uv'])
    for i,item in enumerate(source.get('meshes',[])):
        faces=[tuple(item['indices'][j:j+3]) for j in range(0,len(item['indices']),3)]
        PARTS.setdefault('rocket_'+item['part'],[]).append((item.get('name',str(i)),
            'rocket_'+item['material'],item['positions'],faces,item.get('uv')))
    return source


def obj(path, pieces, offset=(0,0,0), materials=False):
    path.parent.mkdir(parents=True,exist_ok=True)
    lines=['# Immersive Astra mesh. OpenGL right-handed OBJ; Assimp converts Z to Minecraft.']
    if materials: lines.append('mtllib launch.mtl')
    count=0;texture_count=0
    for name,mat,points,faces,uv in pieces:
        lines.extend(['o '+name,'usemtl '+mat])
        for p in points: lines.append('v '+' '.join(f'{(p[i]-offset[i])*(-1 if i==2 else 1):.6f}' for i in range(3)))
        # Atlas boxes use a material tile. Authored polygon meshes retain their UVs.
        coords=uv if uv and isinstance(uv[0],list) else (
            [(uv[0],uv[1]),(uv[2],uv[1]),(uv[2],uv[3]),(uv[0],uv[3])]*2 if uv else [(0,0)]*len(points))
        coords=(coords*((len(points)+len(coords)-1)//len(coords)))[:len(points)]
        if materials and not mat.startswith('rocket_'):
            for face in faces:
                a,b,c=(points[i] for i in face[:3])
                u=[b[i]-a[i] for i in range(3)];v=[c[i]-a[i] for i in range(3)]
                normal=[u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]]
                axes=[i for i in range(3) if i!=max(range(3),key=lambda i:abs(normal[i]))]
                for i in face:lines.append(f'vt {points[i][axes[0]]*.25:.6f} {points[i][axes[1]]*.25:.6f}')
                lines.append('f '+' '.join(f'{count+i+1}/{texture_count+j+1}' for j,i in reversed(list(enumerate(face)))))
                texture_count+=len(face)
        else:
            for p in coords: lines.append(f'vt {p[0]:.6f} {1-p[1]:.6f}')
            for face in faces: lines.append('f '+' '.join(f'{count+i+1}/{texture_count+i+1}' for i in reversed(face)))
            texture_count+=len(points)
        count+=len(points)
    path.write_text('\n'.join(lines)+'\n',encoding='ascii')


def generate():
    site()
    original=rocket()
    ASSETS.mkdir(parents=True,exist_ok=True)
    manifest=[]
    for part,pieces in PARTS.items():
        points=[p for piece in pieces for p in piece[2]]
        low=[min(p[i] for p in points) for i in range(3)]
        high=[max(p[i] for p in points) for i in range(3)]
        center=[round((low[i]+high[i])/2,6) for i in range(3)]
        obj(ASSETS/(part+'.obj'),pieces,materials=True)
        collidable=not part.startswith(('rocket_chute','rocket_recovery'))
        if collidable:
            obj(DATA/'assimp_collision_models/launch'/(part+'.obj'),pieces,center)
            cell=.5 if part.startswith('site_') else .25 if part.startswith('tower') else .125 if part in ('lift','landing','bridge') else .25
            profile={'version':1,'model':f'immersiveastra:assimp_collision_models/launch/{part}.obj',
                     'cubeSize':cell,'mergeBoxes':True,'maxBoxes':4096,'maxVoxels':4000000,
                     'fill':'surface' if part in ('lift','landing','bridge') or part.startswith(('tower','rocket_cm','rocket_cabin','rocket_hatch','rocket_adapter')) else 'solid'}
            target=DATA/'assimp_mesh_collisions'/('launch_'+part+'.json')
            target.parent.mkdir(parents=True,exist_ok=True)
            target.write_text(json.dumps(profile,indent=2)+'\n',encoding='ascii')
        manifest.append({'part':part,'center':center,'min':low,'max':high,'collision':collidable})
    mtl=[]
    for name,color in MATERIALS.items():
        mtl += ['newmtl '+name,'Kd '+(' '.join(map(str,color[:3])) if name.startswith('rocket_') else '1 1 1'),'d '+str(color[3]),'illum 2']
        if name.startswith('rocket_'):
            material=original['materials'][name.removeprefix('rocket_')]
            if material.get('texture'):
                texture=RES/'assets'/material['texture'].replace(':','/')
                shutil.copyfile(texture,ASSETS/texture.name)
                mtl.append('map_Kd '+texture.name)
        else:mtl.append('map_Kd site_'+name+'.png')
    (ASSETS/'launch.mtl').write_text('\n'.join(mtl)+'\n',encoding='ascii')
    (ASSETS/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='ascii')
    # Collision manifests are server resources and cannot be overridden by a client pack.
    (DATA/'assimp_collision_models/launch/manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='ascii')
    if '--blend' in sys.argv:
        return manifest
    from PIL import Image,ImageDraw
    import random
    rng=random.Random(4172)
    for name,color in MATERIALS.items():
        if name.startswith('rocket_'):continue
        tile=Image.new('RGB',(128,128));px=tile.load()
        for y in range(128):
            for x in range(128):
                grain=rng.uniform(-.018,.018)
                seam=-.08 if x in (0,1,126,127) or y in (0,1,126,127) else 0
                if name=='refractory' and (y%32<2 or (x+(64 if y//32%2 else 0))%64<2):seam=-.13
                if name=='steel' and y%16==0:grain-=.025
                if name=='safety' and (x+y)//24%2==0:px[x,y]=(34,40,42);continue
                px[x,y]=tuple(max(0,min(255,round((c+grain+seam)*255))) for c in color[:3])
        if name in ('white','steel','frame','panel'):
            draw=ImageDraw.Draw(tile)
            for x in (6,121):
                for y in (6,121):draw.ellipse((x-1,y-1,x+1,y+1),fill=(60,67,68))
        tile.save(ASSETS/('site_'+name+'.png'))
    image=Image.new('RGBA',(32,32))
    draw=ImageDraw.Draw(image)
    draw.rectangle((3,6,28,28),fill='#26343b',outline='#10181d',width=2)
    draw.rectangle((5,8,26,25),fill='#a9b5b7')
    for x in (7,22):draw.rectangle((x,6,x+2,28),fill='#50626b')
    draw.rectangle((11,11,20,21),fill='#26343b')
    draw.polygon([(15,12),(18,15),(18,19),(20,21),(12,21),(14,19),(14,15)],fill='#edf1ee')
    draw.rectangle((4,24,27,26),fill='#d4a342')
    for x in range(5,26,5):draw.polygon([(x,24),(x+2,24),(x,26),(x-2,26)],fill='#26343b')
    icon=RES/'assets/immersiveastra/textures/item/launch_vehicle_kit.png'
    icon.parent.mkdir(parents=True,exist_ok=True)
    image.save(icon)
    return manifest


def blender():
    import bpy
    from mathutils import Vector
    bpy.ops.object.select_all(action='SELECT')
    bpy.ops.object.delete(use_global=False)
    mats={}
    for name,color in MATERIALS.items():
        mat=bpy.data.materials.new(name)
        preview=color
        if name.startswith('rocket_'):
            preview={'white':(.91,.93,.92,1),'stage1':(.91,.93,.92,1),'stage2':(.91,.93,.92,1),'stage3':(.91,.93,.92,1),
                     'graphite':(.055,.067,.07,1),'steel':(.48,.55,.57,1),'cabin':(.65,.70,.69,1),'seat':(.11,.18,.19,1),
                     'heatshield':(.12,.13,.13,1),'amber':(.87,.58,.18,1),'screen':(.055,.12,.11,1),'glass':(.32,.61,.68,.22)}.get(name[7:],color)
        mat.diffuse_color=preview
        mat.use_nodes=True
        mat.node_tree.nodes.get('Principled BSDF').inputs['Base Color'].default_value=preview
        mats[name]=mat
    for part,pieces in PARTS.items():
        if part.startswith(('rocket_chute','rocket_recovery')):continue
        collection=bpy.data.collections.new(part)
        bpy.context.scene.collection.children.link(collection)
        for name,mat,points,faces,_ in pieces:
            mesh=bpy.data.meshes.new(name)
            mesh.from_pydata([(p[0],-p[2],p[1]) for p in points],[],faces)
            mesh.materials.append(mats[mat])
            ob=bpy.data.objects.new(name,mesh)
            collection.objects.link(ob)
            if part.startswith('lift'): ob.location.z=8.25
            if part=='lift_door':ob.hide_render=True;ob.hide_viewport=True
            if part.startswith('rocket_'): ob.location.z=121.1
    bpy.context.scene.world.color=(.16,.18,.2)
    scene=bpy.context.scene
    scene.render.engine='CYCLES'
    scene.cycles.samples=24
    scene.render.resolution_x=1200
    scene.render.resolution_y=1200
    scene.render.resolution_percentage=100
    bpy.ops.object.light_add(type='AREA',location=(70,-65,155))
    bpy.context.object.data.energy=70000
    bpy.context.object.data.shape='DISK'
    bpy.context.object.data.size=100
    bpy.ops.object.camera_add(location=(175,-225,170))
    camera=bpy.context.object
    camera.rotation_euler=(Vector((0,0,66))-camera.location).to_track_quat('-Z','Y').to_euler()
    camera.data.type='ORTHO'
    camera.data.ortho_scale=172
    scene.camera=camera
    target=ROOT/'art/spacecraft/launch_complex'
    target.mkdir(parents=True,exist_ok=True)
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(target/'asterion_launch_complex.blend'))
    scene.render.filepath=str(target/'launch_complex.png')
    bpy.ops.render.render(write_still=True)


if __name__=='__main__':
    manifest=generate()
    print('Generated',len(manifest),'native components')
    if '--blend' in sys.argv: blender()
