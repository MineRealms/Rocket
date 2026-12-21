g('KEPLER | GT Ring Hulls')
for x in range(-96,96):
    for y in range(-96,96):
        a,d=sorted((x if x>=0 else -x-1,y if y>=0 else -y-1))
        if d<24 or a>=78: continue
        shaft=a<5 and 82<=d<92
        if d>=56 and not shaft:
            for z,m in ((24,'robust'),(25,'deck'),(44,'steel'),(45,'robust')):
                G(0,x,y,z,m)
            outer=d>=94
            if d<58 or outer or a>=76:
                port=a<5 or 51<=a<61
                win=outer and (7<=a<19 or 22<=a<34 or 38<=a<50 or 64<=a<76)
                for z in range(26,44):
                    if port and z<34: continue
                    if win and 30<=z<34: continue
                    if d==95 and a<76 and z>=36: continue
                    m='robust'
                    if z in (29,34,43): m='steel'
                    elif a>=76: m='frame' if d%8==0 else 'zb'
                    elif outer and a in (5,6,19,21,34,37,50,61,63,75): m='steel'
                    elif z==35: m='vent'
                    elif d<58 and z>=40: m='zb'
                    G(0,x,y,z,m)
        if d<64:
            for z,m in ((46,'robust'),(47,'steel'),(48,'deck'),
                        (65,'steel'),(66,'robust'),(67,'zb')):
                G(0,x,y,z,m)
        elif a<5 and d<95 and not shaft:
            G(0,x,y,48,'deck')
            if d>=92 and a==4:
                for z in (46,47): G(0,x,y,z,'frame')
        if d<26 or 64<=d<67:
            for z in range(49,68 if d>=64 else 65):
                if d>=64:
                    if a<5 and z<57: continue
                    if a<60 and 58<=z<62: continue
                    if d==66 and a<60 and z>=62: continue
                m='robust'
                if z in (49,56,62,67): m='steel'
                elif z==57: m='zb'
                elif a>=60: m='steel' if a in (60,64) else 'zb'
                elif d>=64 and a%12 in (5,6): m='frame'
                elif z==55: m='vent'
                G(0,x,y,z,m)

g('KEPLER | Pressure Panoramas')
for i in range(4):
    for k in (-1,1):
        for u in (13,28,44,70):
            t=k*u
            B(i,t,95,32,12,1.28,4,'glass',.05)
            for z in (30.15,33.85):
                B(i,t,95,z,12,1.78,.3,'steel')
            for j in (-5.85,-2,2,5.85):
                B(i,t+j,95,32,.26,1.7,3.7,'ink')
            B(i,t,95.89,30.45,10,.09,.09,'ice',.012)
    B(i,0,65.5,60,120,1.96,4,'glass',.04)
    for z in (58.18,61.82):
        B(i,0,65.5,z,120,2.8,.36,'ink')
    for u in range(-60,61,5):
        B(i,u,65.5,60,.42 if u%10==0 else .19,2.62,3.64,'steel')
    for u in range(-55,60,10):
        B(i,u,66.85,58.46,8.8,.12,.15,'ice')
    for k in (-1,1):
        for u in (6,18,30,42,54):
            B(i,k*u,67.22,53.5,1.7,.48,9,'ink')
            B(i,k*u,67.57,53.5,1.12,.34,8.6,'ivory')
            B(i,k*u,67.78,55.6,1.14,.12,1.3,'uv')
    B(i,0,67.18,57.5,10,.38,.86,'steel')
    B(i,0,67.4,57.5,7.8,.1,.19,'ice')

g('KEPLER | Whipple Armor and Registry')
for i in range(4):
    for v,w,p,h,H,label in ((95,76,16,36,8,'KEPLER'),
                            (66,60,12,62,6,'UHV')):
        B(i,0,v+.31,h+.66,2*w,.62,1.32,'uv',.04)
        B(i,0,v+.34,h+1.53,2*w,.68,.42,'ink')
        z=h+(H+1.74)/2
        ht=H-1.74
        B(i,0,v+.32,z,2*p,.64,ht,'ink',.06)
        S(i,0,v+.69,z,label,3.68 if H==8 else 3.04,'ivory')
        for k in (-1,1):
            B(i,k*(p-1),v+.74,z,.56,.24,ht-.66,'uv')
            for j in range((w-p)//12):
                u=k*(p+6+12*j)
                B(i,u,v+.25,z,12,.5,ht,'base')
                if j==1:
                    B(i,u,v+.55,z,10.5,.32,ht-.54,'ink')
                    for q in range(-4,5):
                        B(i,u+q,v+.78,z,.58,.23,ht-1.12,'steel')
                else:
                    B(i,u,v+.64,z,10.72,.52,ht-.32,'ivory',.11)
                    B(i,u+k*3.85,v+.93,z,.74,.1,ht-.67,
                      'uv' if j==0 else 'chalk')
                B(i,u+k*5.72,v+.63,z,.56,.68,ht,'steel',.04)
                B(i,u+k*5.72,v+.94,h+.66,.54,.1,1.16,'uv')
    for k in (-1,1):
        for j in range(3):
            u=k*(64+j*11)
            B(i,u,95.77,35.45,5,.36,.36,'amber' if j else 'ice')
