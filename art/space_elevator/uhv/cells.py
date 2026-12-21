"""Minecraft construction plan in (X, height, Z), relative to the heavy ground datum."""
import json
from itertools import groupby
from pathlib import Path

def rotate(i, x, z):
    for _ in range(i):
        x, z = z, -x
    return x, z

def footprint(data):
    cells = set()
    for p in json.loads((data / 'heavy_ground_structure.json').read_text(encoding='utf8')):
        x, h, z = p['min']
        X, H, Z = p['max']
        cells.update((a,b,c) for a in range(x,X) for b in range(h,H) for c in range(z,Z))
    for x in range(-6,7):
        for z in range(-95,-84):
            for h in range(6):
                if h in (0,5) or z == -85 or abs(x)==6 or (z==-95 and (h>3 or abs(x)>2 or (x,h)==(0,1))):
                    cells.add((x,h,z))
    return cells

def access():
    cells=set()
    for i in range(4):
        for lo,hi,start,end in ((-77,77,68,77),(-21,-13,50,67),(13,21,50,67),(-11,-5,78,88)):
            for u in range(lo,hi+1):
                for v in range(start,end+1):
                    x,z=rotate(i,u,v)
                    cells.add((x,31,z))
        for h in range(33):
            for u,v in [(-8,86),(-8,87)]+([(-9,86),(-7,86)] if 3<=h<30 else []):
                x,z=rotate(i,u,v)
                cells.add((x,h,z))
        for u in (-17,17):
            x,z=rotate(i,u,57)
            cells.add((x+3,32,z) if not i%2 else (x,32,z+3))
    return cells

def wells():
    cells=set()
    for a in (-58,58):
        for b in (-58,58):
            for x in range(-15,16):
                for z in range(-15,16):
                    edge=max(abs(x),abs(z))==15
                    for h in range(20):
                        if ((h==0 and (edge or abs(x)==6 or abs(z)==6 or x==0 or z==0))
                            or (h<=7 and abs(x)==abs(z)==6) or edge and (h in (1,2,19) or abs(x)==abs(z))):
                            cells.add((a+x,8+h,b+z))
    return cells

def game_cells(equipment):
    base=footprint(DATA)
    reserved=access()|wells()
    items=sorted((m,z,h,x) for (x,h,z),m in equipment.items() if (x,h,z) not in base and (x,h,z) not in reserved)
    rows=[]
    for (m,z,h), group in groupby(items,lambda p:p[:3]):
        for _,_,_,x in group:
            if rows and rows[-1][1:]==[x,h,z,m]:
                rows[-1][1]+=1
            else:
                rows.append([x,x+1,h,z,m])
    assert len(items)==sum(b-a for a,b,_,_,_ in rows)
    (DATA/'heavy_titan_fitout.json').write_text(json.dumps(rows,separators=(',',':'))+'\n',encoding='utf8')
    print('Titan additional casing cells',len(items),'types',sorted({m for m,_,_,_ in items}))
    grid=panels(base)
    for pos in reserved|set(equipment):
        for a in range(3):
            for sign in (0,1):
                grid[a,pos[a]+sign].add((pos[(a+1)%3],pos[(a+2)%3]))
    return grid
