for i in range(4):
    X=lambda u,v,h,a,d,t,m:B(i,u,v,h,a,d,t,m)
    L=lambda p,q,w,m:R(i,p,q,w,m)
    g('KEPLER Roof | Load Transfer')
    for u in range(-19,19):
        for v in range(29,35):
            G(i,u,v,68,'robust' if abs(u)>=14 else ('vent' if v==34 else 'steel'))
    for k in (-1,1):
        x=17*k
        X(x,31.5,69.45,4.6,6.6,1,'base')
        X(x,31.5,70,4.1,6.2,.25,'uv')
        for j in (-1,1):
            a=x+j*.85
            L((a,19.8,83),(a,32,69.6),.76,'ivory')
            L((a,19.8,78),(a,29.5,69.5),.62,'steel')
            P=[(a,20+3*t,82.8-3.29*t) for t in range(5)]
            Q=[(a,20+2.35*t,77.8-2.05*t) for t in range(5)]
            for t in range(4):
                L(P[t],Q[t],.32,'base')
                L(Q[t],P[t+1],.29,'steel')
        for t in range(4):
            X(x,21.5+t*3,81.15-t*3.29,2.55,.74,.85,'uv' if t==0 else 'base')
        X(x,26.5,73.6,2.6,1.7,4.7,'base')
        X(x,27.4,73.7,1.9,.22,3.6,'ivory')
    for h in (71.6,75.6):
        X(0,26.5,h,34,1.18,.8,'steel')
        X(0,27.13,h,30,.15,.38,'ivory')
    for t in range(8):
        x=-16+4*t
        L((x,26.5,71.6),(x+4,26.5,75.6),.42,'ivory')
        L((x,26.5,75.6),(x+4,26.5,71.6),.32,'base')
        X(x,26.5,73.6,.42,.84,4,'base')
    X(0,27.38,73.6,10,.55,3.55,'ink')
    S(i,0,27.68,73.65,'KEPLER  /  0'+str(i+1),1.02,'ivory')

    g('KEPLER Roof | Thermal Headers')
    for j,m in enumerate(('steel','copper','ivory','steel')):
        v=29.45+1.35*j
        h=70.9-.38*j
        C(i,0,v,h,.47,30.6,m,'X',12)
        for x in (-14,-7,0,7,14):
            C(i,x,v,h,.56,.36,'base','X',12)
            X(x,v,(h+68.95)/2,.35,.72,h-68.95,'steel')
        for k in (-1,1):
            X(k*15,v,h,.99,1.04,1.03,'gold' if j==1 else 'base')
            X(k*15,v,(69+h)/2,.84,.84,h-68.94,m)

    g('KEPLER Roof | EVA Promenade')
    for k in (-1,1):
        for v in range(37,62,4):
            X(k*2,v,68.08,3.94,3.93,.2,'chalk')
            X(k*3.58,v,68.2,.16,3.86,.05,'gold')
            X(k*.45,v,68.2,.18,2,.05,'base')
        for u in range(6,35,4):
            for v in (55,59):
                X(k*u,v,68.08,3.93,3.93,.2,'ivory')
            X(k*u,53.48,68.2,3.8,.18,.05,'uv')
            X(k*u,60.45,68.2,3.8,.22,.05,'base')
        for v in (39,47,55):
            L((k*2.55,v+.8,68.23),(k*.8,v-.65,68.23),.14,'teal')
    if i==2:
        s(16,-57.1,68.205,'TITAN   //   EVA',2.35,'ink','UP')
        s(-16,-57.1,68.205,'KEPLER   03',2.35,'ink','UP')

    g('KEPLER Roof | Refuge and Radiators')
    for k in (-1,1):
        for j in range(3):
            x=k*(9+8*j)
            for u in range(x-3,x+3):
                for v in range(36,52):
                    G(i,u,v,68,'cold' if k<0 else ('control' if v==51 else 'uvh'))
            X(x,44,69.22,7.3,16.6,.52,'base')
            if k<0:
                X(x,44,69.57,6.8,15.9,.24,'ink')
                for t in range(10):
                    X(x,37.2+t*1.5,69.87,6.3,.82,.46,'steel')
                for a in (-3.32,3.32):
                    X(x+a,44,69.9,.32,16,.75,'ivory')
                X(x,52,69.65,5.8,.38,.48,'copper')
            else:
                X(x,44,70.65,6.65,15.8,2.5,'carbon')
                for t in range(4):
                    X(x,38.25+3.8*t,71.48,6.92,3.65,1.62,'ivory')
                X(x,39,72.36,5.8,1.2,.18,'uv')
                X(x,45,72.39,4.6,4.8,.23,'foil')
                X(x,52,70.76,4.6,.42,2.45,'ivory')
                X(x,52.25,70.65,3.2,.19,2.16,'ink')
                X(x,52.37,71.43,2.5,.08,.16,'ice')
                S(i,x,52.38,70.52,'EVA  0'+str(j+1),.55,'ivory')

    g('KEPLER Roof | Tracking Arrays')
    for k in (-1,1):
        x=k*42
        for u in range(x-5,x+5):
            for v in range(53,61):
                G(i,u,v,68,'cpu' if v==60 else 'power')
        X(x,57,69.5,9.8,7.9,1.1,'ivory')
        X(x,57,70.3,6,5,.65,'foil')
        X(x,57,73,1.4,1.4,5.8,'base')
        for a in (-1,1):
            L((x+a*4,57,70),(x,57,75),.45,'steel')
            X(x+a*2.25,57,76,4.4,1.2,4,'ivory')
            X(x+a*2.25,57.65,76,4.12,.2,3.7,'cell')
        X(x,57,78,.29,.29,5,'steel')
        X(x,57,80.55,.38,.38,.32,'red')
