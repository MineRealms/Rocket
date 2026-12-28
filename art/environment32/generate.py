"""Original IA industrial maintenance artwork. Run with Python 3 + Pillow."""
from pathlib import Path
import json
import math
import random
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[2] / 'common/src/main/resources/assets/immersiveastra'
ink, dark, low, mid, light, edge = '#17212b', '#2a3843', '#50606e', '#8798a2', '#c6d2d5', '#eff4f1'
cyan, teal, navy = '#94faff', '#35b9c2', '#236373'
gold, rust, amber = '#ffc667', '#a35728', '#ed8e35'

def write(key, data):
    path = root / (key + '.json')
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')

def start():
    global im, draw
    im = Image.new('RGBA', (32, 32))
    draw = ImageDraw.Draw(im)

def box(x, y, w, h, fill):
    draw.rectangle((x,y,x+w-1,y+h-1),fill)

def frame(x, y, w, h, fill=mid, top=edge, base=dark):
    box(x,y,w,h,base)
    box(x,y,w-1,h-1,top)
    if w>2 and h>2:box(x+1,y+1,w-2,h-2,fill)

def fan(x,y,r):
    for k,col in [(r,low),(r-1,edge),(r-2,dark),(r-3,ink)]:
        draw.ellipse((x-k,y-k,x+k,y+k),col)
    for i in range(6):
        def point(a,rad):
            t = i*math.pi/3 + a
            return round(x+math.cos(t)*rad),round(y+math.sin(t)*rad)
        draw.polygon([point(0,1),point(0,r-3),point(.4,r-3),point(.7,2)],low)
        draw.line([point(0,2),point(0,r-3)],mid)
    frame(x-1,y-1,3,3,teal,light,low)

def export(name, block=False):
    folder='block' if block else 'item'
    path=root/'textures'/folder
    path.mkdir(parents=True,exist_ok=True)
    rnd=random.Random(name)
    metal=Image.new('RGBA',(32,32))
    normal=Image.new('RGBA',(32,32))
    original=im.copy()
    for y in range(32):
        for x in range(32):
            r,g,b,a=original.getpixel((x,y))
            if not a:continue
            led=g>170 and b-r>50
            steel=max(r,g,b)-min(r,g,b)<35
            grain=rnd.randint(-3,3) if steel else rnd.randint(-5,5)
            im.putpixel((x,y),tuple(max(0,min(255,v+grain)) for v in (r,g,b))+(255,))
            if block:
                def h(i,j):return sum(original.getpixel((i%32,j%32))[:3])//3
                dx=(h(x-1,y)-h(x+1,y))//5
                dy=(h(x,y+1)-h(x,y-1))//5
                normal.putpixel((x,y),(128+dx,128+dy,255,210+h(x,y)//6))
                metal.putpixel((x,y),(150+grain if steel else 78,230 if steel and r<160 else 11,0,158 if led else 0))
    im.save(path/(name+'.png'))
    if block:
        normal.save(path/(name+'_n.png'))
        metal.save(path/(name+'_s.png'))
    else:write('models/item/'+name,{'parent':'minecraft:item/generated','textures':{'layer0':'immersiveastra:item/'+name}})

for top in (True,False):
    start()
    frame(0,0,32,32,low,mid,ink)
    frame(1,1,30,30,light,edge,mid)
    for x in (2,28):
        for y in (2,28):
            frame(x,y,2,2,low,dark,mid)
    if top:
        fan(15,15,12)
        for x in (3,25):
            for y in (6,21):frame(x,y,4,5,mid,edge,low)
        for k in range(3):box(12+k*3,29,2,1,teal)
    else:
        frame(4,3,24,18,dark,low,edge)
        frame(5,4,10,15,ink,mid,low)
        for y in range(6,18,2):
            box(6,y,8,1,mid)
            box(6,y,5,1,light)
        frame(16,4,11,9,navy,ink,mid)
        draw.line([(17,9),(19,9),(20,7),(21,10),(23,6),(24,8),(25,8)],cyan)
        box(18,11,4,1,teal)
        for k in range(3):frame(16+4*k,15,3,4,cyan if k!=2 else gold,teal if k!=2 else amber,ink)
        frame(4,22,24,6,low,mid,edge)
        for k,col in enumerate((teal,amber)):
            x=6+6*k
            frame(x,23,5,4,ink,dark,mid)
            box(x+1,24,3,2,col)
        for x in range(19,27,3):draw.line([(x,26),(x+1,23)],ink,2)
        box(5,29,15,1,teal)
        box(20,29,7,1,low)
    export('environmental_service'+('_top' if top else ''),True)

ident='environmental_service'
tex='immersiveastra:block/'+ident
write('blockstates/'+ident,{'variants':{'':{'model':tex}}})
write('models/block/'+ident,{'parent':'minecraft:block/cube_column','textures':{'end':tex+'_top','side':tex}})
write('models/item/'+ident,{'parent':tex})

start()
frame(5,6,22,22,dark,low,ink)
frame(6,4,20,22,low,light,ink)
frame(8,6,16,18,ink,teal,navy)
for x in range(9,23,2):
    box(x,7,1,16,light)
    box(x+1,7,1,16,mid)
    box(x,7,1,3,edge)
for y in (10,19):frame(7,y,18,2,light,mid,low)
box(11,26,10,1,cyan)
export('dust_filter')

start()
frame(11,2,10,5,low,mid,ink)
for x in range(12,21,2):box(x,2,1,4,light)
draw.polygon([(10,6),(21,6),(25,10),(25,27),(22,30),(8,30),(5,27),(5,10)],ink)
frame(7,9,17,20,navy,light,low)
frame(8,10,15,17,'#218ca5',teal,dark)
box(9,12,2,12,cyan)
box(12,7,8,2,mid)
for y in (9,25):frame(6,y,19,3,mid,edge,low)
for ang in (0, math.pi/3, -math.pi/3):
    x=round(5*math.cos(ang));y=round(5*math.sin(ang))
    draw.line((16-x,18-y,16+x,18+y),edge,2)
box(15,17,3,3,navy)
export('coolant_pack')

start()
frame(10,5,12,7,ink,mid,dark)
box(12,7,8,3,(0,0,0,0))
frame(2,10,28,18,low,ink,ink)
frame(3,10,26,16,rust,gold,dark)
frame(4,11,24,6,amber,gold,low)
box(3,17,26,2,ink)
for x in (6,22):
    frame(x,11,4,15,mid,light,dark)
    frame(x,16,4,6,low,edge,ink)
frame(11,14,10,10,dark,low,ink)
draw.line((13,21,18,16),light,2)
box(16,16,3,3,edge)
box(18,15,2,2,dark)
export('maintenance_kit')

start()
for x in (7,24):
    draw.line((x,9,15,16,x,23),ink,5)
    draw.line((x,9,15,16,x,23),mid,2)
    for y in (8,23):fan(x,y,6)
frame(10,10,12,13,light,edge,ink)
frame(12,12,8,6,dark,low,mid)
box(13,14,6,2,teal)
box(14,14,3,1,cyan)
for x in (11,19):frame(x,20,3,5,amber,gold,rust)
export('service_drone')

start()
frame(10,21,12,9,low,mid,ink)
frame(11,23,10,5,rust,amber,dark)
draw.polygon([(4,8),(27,8),(22,19),(19,23),(12,23),(8,17)],ink)
draw.polygon([(6,9),(25,9),(19,21),(12,21)],mid)
for i in range(4):frame(5+i*2,10+i*3,22-i*4,3,light if i!=1 else teal,edge,low)
draw.ellipse((3,3,28,13),ink)
draw.ellipse((4,3,27,11),light)
draw.ellipse((6,5,25,10),dark)
draw.ellipse((10,6,21,9),teal)
draw.ellipse((12,6,20,8),ink)
export('storm_collector')

start()
rnd=random.Random(214)
for x,y,k in [(15,10,5),(11,15,6),(19,16,6),(8,20,6),(16,21,7),(24,21,5)]:
    draw.ellipse((x-k,y-k,x+k,y+k),ink)
    draw.ellipse((x-k+1,y-k+1,x+k-1,y+k-1),rust)
    draw.polygon([(x-k+2,y+1),(x-1,y-k+1),(x+k-2,y-1),(x+1,y+2)],'#dd7940')
    for j in range(7):box(x+rnd.randint(1-k,k-1),y+rnd.randint(-2,2),1,1,rnd.choice([gold,rust,amber]))
for x,y in [(4,12),(22,5),(8,6),(26,12),(11,2)]:frame(x,y,3,3,amber,gold,rust)
export('storm_dust')
