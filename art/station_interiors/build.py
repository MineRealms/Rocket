"""blender -b -t 1 --factory-startup -P art/station_interiors/build.py"""
import bpy
import json
import math
import random
import struct
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'common/src/main/resources/assets/immersiveastra'
ROOT = 'immersiveastra:block/station_terminal'
palette = dict(shell='e3e8e8', silver='a6b3bf', seam='445564', rubber='232e39',
               glass='102333', orange='f39b39', red='de5946', ice='9be8ef',
               mint='46c9aa', blue='528fc6', yellow='f2cb51', violet='9499d9')
bpy.ops.wm.read_factory_settings(use_empty=True)
rng = random.Random(368)
materials = {}


def chunk(kind, data):
    return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))


def finish(name, color):
    rgb = bytes.fromhex(color)
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = [pow(c / 255, 2.2) for c in rgb] + [1]
    materials[name] = mat
    path = ASSETS / 'textures/block/station_terminal' / (name + '.png')
    path.parent.mkdir(parents=True, exist_ok=True)
    pixels = bytearray()
    for y in range(32):
        pixels.append(0)
        grain = rng.randrange(-5, 6) if name == 'silver' else 0
        for x in range(32):
            d = grain + rng.randrange(-4, 5)
            if name == 'glass':
                d = 5 if y % 4 == 0 or x % 4 == 0 else 0
            pixels.extend(max(0, min(255, c + d)) for c in rgb)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 32, 32, 8, 2, 0, 0, 0))
                     + chunk(b'IDAT', zlib.compress(pixels, 9)) + chunk(b'IEND', b''))


for key, color in palette.items():
    finish(key, color)


def box(mat, x, y, z, w, h, d, angle=0):
    # 1 m = 1 block. Front is Blender -Y, Minecraft south.
    mesh = bpy.data.meshes.new(mat)
    mesh.from_pydata([(a*w/32, -c*d/32, b*h/32) for a, b, c in
                      [(-1,-1,-1),(1,-1,-1),(1,1,-1),(-1,1,-1),
                       (-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1)]], [],
                     [(3,2,1,0),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)])
    obj = bpy.data.objects.new(mat, mesh)
    group.objects.link(obj)
    obj.location = ((x+w/2-8)/16, -(z+d/2)/16, (y+h/2-8)/16)
    obj.rotation_euler.x = math.radians(angle)
    mesh.materials.append(materials[mat])


def export(obj):
    points = [(round((obj.location.x + v.co.x)*16+8, 4),
               round((obj.location.z + v.co.z)*16+8, 4),
               round(-(obj.location.y + v.co.y)*16, 4)) for v in obj.data.vertices]
    low, high = points[0], points[6]
    assert all(0 <= a < b <= 16 for a,b in zip(low, high))
    result = {'from': low, 'to': high, 'faces': {}}
    if obj.rotation_euler.x:
        result['rotation'] = dict(axis='x', angle=round(math.degrees(obj.rotation_euler.x), 1),
                                  origin=[round((a+b)/2, 4) for a,b in zip(low, high)])
    for side in ('up', 'down', 'north', 'south', 'east', 'west'):
        result['faces'][side] = {'texture': '#' + obj.active_material.name}
    return result


def shell(accent):
    box('seam', .25,.25,0, 15.5,15.5,1)
    box('silver', .5,.5,1, 15,15,1)
    box('shell', 1,7.5,2, 14,7.75,1.35)
    box('rubber', 1.6,8,3.35, 12.8,6.65,.55)
    box('glass', 2,8.5,3.9, 12,5.75,.1)
    box(accent, 2,14.7,3.35, 4,.35,.21)
    for x in (.25,14.75):
        box('shell', x,.7,2, 1,6.6,1.6)
        for y in (1,6.5):
            box('seam', x+.25,y,3.6, .5,.5,.12)
    for i in range(4):
        box('seam', 11+i*.75,14.7,3.35, .5,.35,.2)
    box('rubber', 1.25,.75,2, 13.5,6.7,.75)


def equipment(k):
    if k == 0:
        # Ceramic insulators, recessed handles and a common copper bus.
        box('seam',1.3,6.85,2.75,13.4,.55,2.95)
        for i,x in enumerate((1.75,5,8.25,11.5)):
            box('orange',x+.7,6.8,5.7,1.4,.42,.32)
            box('rubber',x+.55,3.95,6.1,1.7,.56,.22)
            box('mint' if i<3 else 'yellow',x+.73,4.05,6.32,.5,.3,.12)
            box('silver',x+1.8,4.06,6.32,.32,.27,.12)
            box('silver', x,1.15,2.75, 2.8,5.9,2.7)
            box('shell', x,1.65,5.45, 2.8,4.9,.65)
            box('yellow', x,5,6.1, 2.8,.65,.2)
            for y in (2.1,2.85,3.6):
                box('seam', x+.55,y,6.1, 1.7,.35,.15)
    elif k == 1:
        for x in (4.5,11.5):
            box('silver', x-1,1,2.75, 2,6,1.6)
            box('seam', x-1.5,2.5,4.35, 3,3,1)
            for y in (2.1,5.1):
                box('red', x-2,y,5.35, 4,.8,1)
            for a in (x-2,x+1.2):
                box('red', a,2.9,5.35, .8,2.2,1)
            box('red', x-.4,2.9,5.35, .8,2.2,1)
            box('shell', x-.45,3.55,6.35, .9,.9,.35)
            box('shell',x-.8,3.2,6.7,1.6,1.6,.12)
            box('rubber',x-.12,3.47,6.82,.24,1.06,.1)
    elif k == 2:
        box('silver', 1.5,1,2.75, 13,1,4)
        for i, tint in enumerate(('mint','ice','blue','violet','mint')):
            x = 2+i*2.5
            box('ice', x,2,3.15, 1.8,3.7,1.85)
            box(tint, x,2,5, 1.8,1.3+i%3*.65,.25)
            box('shell', x+.25,5.7,3.5, 1.3,.55,1.25)
            box('seam', x,6.25,3.15, 1.8,.7,1.9)
        box('shell', 1.5,2,5.65, 13,.7,.75)
    elif k == 3:
        box('seam', 2,2,2.75, 12,2.65,4.8)
        box('shell', 1.75,3.8,2.7, 12.5,1.7,6,22.5)
        box('rubber', 3.1,5.31,3.7, 9.8,.45,4,22.5)
        for row in range(3):
            for col in range(7):
                key = 'orange' if col == 6 else ('ice' if col == 0 else 'silver')
                box(key, 3.55+col*1.3,6.19-row*.46,4.35+row*1.11, 1,.32,.84,22.5)
        for x in (1,14.25):
            for y in (2,6.5):
                box('silver', x,y,2.75, .75,.75,5.25)
            box('seam', x,2,8, .75,5.25,.75)
            box('blue', x,3,8.75, .75,3,.18)
    elif k == 4:
        for x in (1.75,8.25):
            box('silver', x,1,2.75, 6,6,3.35)
            box('shell', x+.35,1.35,6.1, 5.3,5.3,.55)
            box('orange', x+.35,5,6.65, 5.3,.75,.22)
            box('seam', x+1.4,2,6.65, 3.2,1,.28)
            for t in (0,.45,.7,1.15):
                box('rubber', x+1+t,3.7,6.65, .16,.85,.1)
    elif k == 5:
        box('silver', 1.7,1,2.75, 12.6,1,4)
        for x in (2.25,12.25):
            box('shell', x,2,3.2, 1.5,5,2)
            box('violet', x,5,5.2, 1.5,1,.5)
        box('seam', 3.75,6,3.3, 8.5,1,1.8)
        box('shell', 6,4.2,3, 4,2.8,3.25)
        box('orange', 7.25,3.4,4, 1.5,.8,1.5)
        for i in range(5):
            box('silver', 4.25+i*1.55,2,3, 1.3,.65,3.4)
    else:
        for x in (2,12):
            box('seam', x,2,0, 2,12,1)
        for i, mat in enumerate(('silver','rubber','silver')):
            y = 2.5+i*4
            box(mat, 0,y,1, 16,3,2.35)
            box('orange' if i==1 else 'blue',0,y+2.1,3.35,16,.34,.1)
            for x in (4.15,11.36):
                box('rubber',x,y-.07,.94,.49,3.14,2.62)
                box('silver',x+.09,y+.45,3.56,.31,2.1,.17)
            box('seam' if i != 1 else 'silver', 0,y+.3,3.35, 16,.38,.1)
            for x in (2,12):
                box('shell', x,y-.2,1, 2,3.4,2.9)
                box('blue' if i != 1 else 'orange', x+.5,y-.2,3.9, 1,3.4,.1)


def save(file, value):
    p = ASSETS / (file+'.json')
    p.parent.mkdir(exist_ok=True, parents=True)
    p.write_text(json.dumps(value, separators=(',', ':'))+'\n', encoding='utf8')


variants = {}
for index, accent in enumerate(('yellow','red','mint','blue','orange','violet',None)):
    name = 'station_terminal' + ('_'+str(index) if index else '')
    group = bpy.data.collections.new(name)
    bpy.context.scene.collection.children.link(group)
    if accent:
        shell(accent)
    equipment(index)
    parts = [export(o) for o in group.objects]
    textures = {o.active_material.name: ROOT+'/'+o.active_material.name for o in group.objects}
    textures['particle'] = '#silver'
    model = 'immersiveastra:block/'+name
    save('models/block/'+name, dict(parent='block/block', textures=textures, elements=parts))
    save('models/item/'+name, dict(parent=model, display={'gui': dict(rotation=[25,25,0],
        translation=[1,0,0], scale=[.82]*3)}))
    for direction, angle in zip(('south','west','north','east'), range(0,360,90)):
        variants[f'facing={direction},kind={index}'] = dict(model=model, y=angle)
    for obj in group.objects:
        obj.location.x += index*1.15
save('blockstates/station_terminal', dict(variants=variants))
bpy.context.preferences.filepaths.save_version = 0
bpy.ops.wm.save_as_mainfile(filepath=str(HERE/'terminals.blend'), compress=True)
