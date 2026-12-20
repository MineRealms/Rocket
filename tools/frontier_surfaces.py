"""Bake the frontier 32x textures from 16x colour masks. Python 3.10+, Pillow."""
import random
import zlib
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
MASKS = ROOT / 'art/frontier'
DST = ROOT / 'forge/src/main/resources/assets/immersiveastra/textures'
# Smoothness, dielectric F0 or LabPBR metal ID, emission, grain amplitude.
FINISH = {
    'enamel': (137, 11, 0, 4),
    'steel': (165, 230, 0, 6),
    'rubber': (43, 9, 0, 7),
    'optic': (215, 11, 112, 2),
    'glass': (227, 10, 0, 1),
    'cloth': (34, 7, 0, 5),
    'stone': (67, 9, 0, 5),
    'brass': (183, 231, 0, 4),
}
TILES = dict(enamel=244, steel=238, rubber=239, optic=250, glass=251)


def clamp(v):
    return min(255, max(0, round(v)))


def eggs():
    body = Image.new('RGBA',(32,32))
    specks = Image.new('RGBA',body.size)
    a, b = ImageDraw.Draw(body), ImageDraw.Draw(specks)
    for y, width in enumerate([4,6,7,8,9,9,10,11,11,12,12,12,12,12,12,12,12,12,11,11,10,9,8,6,4],4):
        a.line((16-width,y,15+width,y), fill='white')
    for x,y,w in [(13,7,2),(9,13,2),(20,12,3),(15,19,3),(23,22,1),(9,23,2),(17,26,1)]:
        b.ellipse((x-w,y-w,x+w,y+w), fill='white')
    return {'egg':body,'egg_spots':specks}


def classify(group, name, x, y, rgb):
    r,g,b = rgb
    if name in TILES:
        return name
    if name in ('track','spring','hull'):
        return {'track':'rubber','spring':'steel','hull':'enamel'}[name]
    if name == 'armored_vehicle':
        if y < 128: return 'rubber'
        if 398 <= y < 420: return 'glass'
        if 444 <= y < 460: return 'optic'
    if b > 130 and g > 155 and b-r > 45:
        return 'optic' if b > 208 else 'glass'
    if r > 168 and r-b > 84 and g > 130:
        return 'brass'
    if group == 'block' and (name == 'exchange_white_bricks' or max(rgb)<75):
        return 'stone'
    if group == 'entity' and name != 'armored_vehicle':
        if 18 <= x < 36 and 20 <= y < 29 and g > r+8: return 'glass'
        if y >= 88: return 'rubber' if y >= 102 else 'cloth'
    if max(rgb)<46: return 'rubber'
    if b > r+17 and 75 < g < 153: return 'steel'
    return 'enamel'


def bake(path, source):
    name = path.stem
    group = path.parts[0]
    rng = random.Random(zlib.crc32(path.as_posix().encode()))
    w,h = source.size
    base = Image.new('RGBA', source.size)
    normal = Image.new('RGBA', source.size, (128,128,255,255))
    spec = Image.new('RGBA', source.size)
    pixels = source.load()
    height = [[0.0]*w for _ in range(h)]
    for y in range(h):
        brush = rng.uniform(-3,3)
        for x in range(w):
            r,g,b,a = pixels[x,y]
            if a == 0: continue
            mat = classify(group,name,x,y,(r,g,b))
            gloss,metal,emission,strength = FINISH[mat]
            grain = rng.triangular(-strength,strength,0)
            tone = grain
            relief = grain*.47
            if mat == 'steel':
                tone += brush
                relief += brush*.55
            elif mat == 'cloth':
                tone += 2 if (x+y)%2 else -2
            elif mat == 'rubber':
                tone += 2 if y%4 == 1 else -1
            elif mat == 'glass':
                tone -= max(0, 3-(x+y*2)%32)
            if name in ('enamel','hull','steel','spring'):
                # Half-depth grooves with a narrow edge highlight. Adjacent tiles share a seam.
                if x == 0 or y == 0:
                    tone -= 28 if mat=='enamel' else 16
                    relief -= 15
                    gloss -= 24
                elif x == 1 or y == 1:
                    tone += 10
                    relief += 4
                elif x in (3,29) and y in (3,29):
                    tone -= 50
                    relief -= 22
                    metal = 230
                elif x in (3,29) and y in (4,30):
                    tone += 15
                if name=='enamel' and y in (24,26) and 19<=x<27:
                    tone -= 24
                    relief -= 7
            elif name in ('rubber','track'):
                if y%8 in (0,1):
                    tone -= 24
                    relief -= 9
            elif name.startswith('egg'):
                tone -= .35*((x-11)**2 + (y-10)**2)
            elif name not in TILES:
                # Follow the actual drawn edges, not a uniform grid over character UVs.
                for dx,dy,k in [(-1,0,1),(0,-1,1),(1,0,-1),(0,1,-1)]:
                    near=pixels[(x+dx)%w,(y+dy)%h]
                    if near[3] == 0 or sum(abs(c-d) for c,d in zip((r,g,b),near))>108:
                        tone += k*5
                        relief -= 4
                if group=='entity' and name!='armored_vehicle':
                    # Visor glint, pressure collar, torso latches and respirator slots.
                    if 16<=x<36 and 20<=y<28 and (x+y//2) in (31,32,35):
                        tone += 15
                    if 100<=x<108 and y in (26,28,30):
                        tone -= 20
                        relief -= 9
                    if x in (14,15,28,29) and y in (53,65):
                        tone += 29
                        relief += 10
                if name=='armored_vehicle' and y<116 and x%8 in (0,1):
                    tone -= 7
                    relief -= 7
            base.putpixel((x,y),tuple(clamp(c+tone) for c in (r,g,b))+(a,))
            height[y][x]=relief
            spec.putpixel((x,y),(clamp(gloss+grain*1.5),metal,0,emission))
    for y in range(h):
        for x in range(w):
            if not pixels[x,y][3]: continue
            dx=height[y][x-1]-height[y][(x+1)%w]
            dy=height[(y+1)%h][x]-height[y-1][x]
            normal.putpixel((x,y),(clamp(128+dx),clamp(128+dy),clamp(255+min(0,height[y][x])),255))
    dest = DST/path
    dest.parent.mkdir(exist_ok=True, parents=True)
    for suffix, img in [('',base),('_n',normal),('_s',spec)]:
        img.save(dest.with_name(name+suffix+'.png'),compress_level=9)


def generate():
    for f in sorted(MASKS.glob('*/*.png')):
        with Image.open(f) as src:
            im = src.convert('RGBA')
            bake(f.relative_to(MASKS),im.resize((2*im.width,2*im.height), Image.Resampling.NEAREST))
    for n,k in TILES.items():
        bake(Path('entity/frontier')/(n+'.png'),Image.new('RGBA',(32,32),(k,k,k,255)))
    palette = {'track':(44,46,40),'spring':(192,161,97),'hull':(100,115,77)}
    for n,c in palette.items():
        bake(Path('item/frontier')/(n+'.png'),Image.new('RGBA',(32,32),c+(255,)))
    for n,img in eggs().items():
        bake(Path('item/frontier')/(n+'.png'),img)


if __name__ == '__main__':
    generate()
