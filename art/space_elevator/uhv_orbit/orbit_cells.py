"""Physical construction cells, in Minecraft X, height, Z relative to the orbital datum."""
import json
from itertools import groupby

def prepare(cells, data):
    for pos in list(cells):
        x,h,z=pos
        if h < -13 or h > 69 or max(abs(x), abs(z)) > 96:
            del cells[pos]
        elif h in (44,65) and x%8==0 and z%8==0:
            cells[pos]='lamp'
    # Walkable connector to the outer command port.
    for x in range(-5,6):
        for z in range(-121,-91):
            cells[x,25,z]='deck'
    for i,side in enumerate(('north','west','south','east')):
        def put(u,h,v,name):
            x,z=u,v
            for _ in range(i):
                x,z=z,-1-x
            cells[x,h,z]=name
        for h in range(-12,50):
            for u in (-1,0):
                put(u,h,88,'robust')
                put(u,h,87,side)
        for u in range(-60,60):
            for h in range(58,62):
                put(u,h,65,'glass')
        for u in (13,28,44,70):
            for k in (-1,1):
                for x in range(k*u-6,k*u+6):
                    for h in range(30,34):
                        put(x,h,95,'glass')
        # Guard the transfer bridge and bound the pressurised passenger tunnels.
        for u in (-17,17):
            for v in range(51,81):
                for h in range(-12,-6):
                    for x in (u-4,u+3):
                        put(x,h,v,'glass' if -11<=h<-8 else 'steel')
            for x in range(u-4,u+4):
                for v in range(50,81):
                    put(x,-6,v,'steel')
        for u in range(-22,22):
            for h in range(-12,-7):
                put(u,h,89,'robust')
    rows=[]
    for (h,z,m),group in groupby(sorted((h,z,m,x) for (x,h,z),m in cells.items()),lambda row: row[:3]):
        for _,_,_,x in group:
            if rows and rows[-1][1:]==[x,h,z,m]:
                rows[-1][1]+=1
            else:
                rows.append([x,x+1,h,z,m])
    assert len(cells)==sum(b-a for a,b,*_ in rows)
    print('Kepler',len(cells),'cells',len(rows),'runs',sorted(set(cells.values())))
    (data/'heavy_kepler.json').write_text(json.dumps(rows,separators=(',',':'))+'\n',encoding='utf8')
