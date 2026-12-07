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
             'glass': (.35, .63, .67, .3), 'panel': (.12, .22, .24, 1)}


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
    # Four slabs leave the flame trench genuinely open. The six GT ports stay exposed.
    for name,lo,hi in [('west',(-32,0,-28),(-12,8,28)),
                       ('east',(12,0,-28),(32,8,28)),
                       ('front',(-12,0,-28),(12,8,-16)),
                       ('back',(-12,0,16),(12,8,28))]:
        # Only a thin deck and separate piers: access space below is intentional.
        box('site_base', name+'_deck', (lo[0],7.5,lo[2]), hi, 'concrete')
    for x in (-30,-15,15,30):
        for z in (-25,-10,10,25):
            box('site_base',f'pier_{x}_{z}',(x-1,0,z-1),(x+1,7.5,z+1),'concrete')
    for z in (-27,27):
        box('site_base',f'rim_{z}',(-32,8,z-.12),(32,8.12,z+.12),'safety')
    for x in (-31,31):
        box('site_base',f'rim_{x}',(x-.12,8,-28),(x+.12,8.12,28),'safety')
    for x in (-6.5,-4.5,-2.5,1.5,3.5,5.5):
        box('site_base',f'port_brow_{x}',(x-.55,7.15,-28.15),(x+.55,7.45,-27.8),'safety')
    # The tower is divided into independent <=32m collision sections.
    for section in range(4):
        part=f'tower_{section}'
        bottom=8+section*32
        top=min(136,bottom+32)
        for x in (18.5,25.5):
            for z in (-1.5,5.5):
                box(part,f'column_{x}_{z}',(x-.28,bottom,z-.28),(x+.28,top,z+.28),'tower')
        for y in range(int(bottom),int(top),8):
            for z in (-1.5,5.5):
                rail(part,f'brace_a_{y}_{z}',(18.5,y,z),(25.5,min(y+8,top),z),.22,'tower')
                rail(part,f'brace_b_{y}_{z}',(25.5,y,z),(18.5,min(y+8,top),z),.22,'tower')
            rail(part,f'rear_{y}',(25.5,y,-1.5),(25.5,min(y+8,top),5.5),.22,'tower')
        # Three shaft walls, open at the access side; no solid-filled cabin volume.
        box(part,'shaft_rear',(23.8,bottom,.1),(24,top,3.9),'white')
        for z in (0,3.85):
            box(part,f'shaft_side_{z}',(20.1,bottom,z),(24,top,z+.15),'steel')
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
        rail('lift',f'grab_{z}',(20.2,1.25,z+.05),(23.5,1.25,z+.05),.10,'safety')
    # Small visible call stations, with independently pickable control entities.
    for part,y in [('controls_lower',8.25),('controls_upper',119.15)]:
        box(part,'station',(19.5,y,4.1),(20.05,y+1.1,4.6),'dark')
        box(part,'screen',(19.45,y+.45,4.16),(19.5,y+.95,4.54),'panel')
        for z in (4.2,4.42):
            box(part,f'button_{z}',(19.4,y+.18,z),(19.48,y+.32,z+.1),'safety')
    # Five visible support shoes leave the exhaust path open.
    for x,z in [(-7,-7),(7,-7),(-7,7),(7,7)]:
        box('clamps',f'shoe_{x}_{z}',(x-1,8,z-1),(x+1,10,z+1),'dark')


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
    count=0
    for name,mat,points,faces,uv in pieces:
        lines.extend(['o '+name,'usemtl '+mat])
        for p in points: lines.append('v '+' '.join(f'{(p[i]-offset[i])*(-1 if i==2 else 1):.6f}' for i in range(3)))
        # Atlas boxes use a material tile. Authored polygon meshes retain their UVs.
        coords=uv if uv and isinstance(uv[0],list) else (
            [(uv[0],uv[1]),(uv[2],uv[1]),(uv[2],uv[3]),(uv[0],uv[3])]*2 if uv else [(0,0)]*len(points))
        coords=(coords*((len(points)+len(coords)-1)//len(coords)))[:len(points)]
        for p in coords: lines.append(f'vt {p[0]:.6f} {1-p[1]:.6f}')
        for face in faces: lines.append('f '+' '.join(f'{count+i+1}/{count+i+1}' for i in reversed(face)))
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
            cell=.5 if part=='site_base' else .25 if part.startswith('tower') else .125 if part in ('lift','landing','bridge') else .25
            profile={'version':1,'model':f'immersiveastra:assimp_collision_models/launch/{part}.obj',
                     'cubeSize':cell,'mergeBoxes':True,'maxBoxes':4096,'maxVoxels':4000000,
                     'fill':'surface' if part in ('lift','landing','bridge') or part.startswith(('tower','rocket_cm','rocket_cabin','rocket_hatch','rocket_adapter')) else 'solid'}
            target=DATA/'assimp_mesh_collisions'/('launch_'+part+'.json')
            target.parent.mkdir(parents=True,exist_ok=True)
            target.write_text(json.dumps(profile,indent=2)+'\n',encoding='ascii')
        manifest.append({'part':part,'center':center,'min':low,'max':high,'collision':collidable})
    mtl=[]
    for name,color in MATERIALS.items():
        mtl += ['newmtl '+name,'Kd '+' '.join(map(str,color[:3])),'d '+str(color[3]),'illum 2']
        if name.startswith('rocket_'):
            material=original['materials'][name.removeprefix('rocket_')]
            if material.get('texture'):
                texture=RES/'assets'/material['texture'].replace(':','/')
                shutil.copyfile(texture,ASSETS/texture.name)
                mtl.append('map_Kd '+texture.name)
    (ASSETS/'launch.mtl').write_text('\n'.join(mtl)+'\n',encoding='ascii')
    (ASSETS/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='ascii')
    # Collision manifests are server resources and cannot be overridden by a client pack.
    (DATA/'assimp_collision_models/launch/manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='ascii')
    if '--blend' in sys.argv:
        return manifest
    from PIL import Image,ImageDraw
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
