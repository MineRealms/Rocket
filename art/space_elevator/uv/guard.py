g('Platform Interlocks')
for j,(y,d) in enumerate(((9.83,-1),(23.17,1))):
    for i,x in enumerate((7.5,13.5,19.5,25.5)):
        op=not j and (i in (0,2) or globals().get("EXPORT", False))
        lamp='ice' if op else 'amber'
        for a in (-1,1):
            X=x+a*2.39
            b(X,y,9.59,.23,.32,1.18,'ink')
            b(X,y,10.17,.25,.34,.12,'ivory')
            b(X,y+d*.17,10.03,.15,.035,.15,lamp)
            X=x+a*1.72
            b(X,y,9.51,1.18,.21,1.02,'uv')
            b(X,y,9.77,1.19,.24,.46,'ivory')
            b(X,y,10.04,1.2,.26,.09,'steel')
            b(X,y+d*.13,9.53,1.15,.03,.065,'gold')
            s(X,y+d*.13,9.79,('C' if j else 'P')+'0'+str(i*2+j+1),.23,'ink','N' if j else 'S')
            X=x+a*(.5625+1.125*op)
            Y=y-d*.055
            b(X,Y,9.54,1.12,.075,.82,'glass')
            for z,m in ((9.13,'uv'),(9.98,'ivory')):
                b(X,Y,z,1.125,.12,.15,m)
            b(X-a*.516,Y,9.56,.09,.13,.98,'ink')
            b(X-a*.516,Y+d*.072,9.84,.055,.025,.27,lamp)
            b(X,Y+d*.045,9.63,.93,.018,.065,'gold')
g('Service Walk Guards')
for y in (15.10,17.90):
    for x in (7.5,13.5,19.5,25.5):
        for a in (-2.44,-1.22,0,1.22,2.44):
            b(x+a,y,9.55,.085,.09,1.1,'steel')
            b(x+a,y,9.1,.16,.18,.2,'ink')
        for z,m,h in ((9.09,'base',.15),(9.55,'steel',.055),(10.1,'gold',.09)):
            b(x,y,z,5,.095,h,m)
g('Transit EVA')
for x,y in ((19.04,8.68),(7.5,11.5)):
    def suit(u,v,z,w,t,h,m):
        b(x+u,y+v,9+z,w,t,h,m,.035)
    for a in (-1,1):
        u=a*.129
        suit(u,.046,.105,.23,.38,.21,'ink')
        suit(u,0,.4,.21,.25,.43,'ivory')
        suit(u,0,.28,.22,.26,.085,'uv')
        suit(u,0,.705,.22,.26,.23,'base')
        u=a*.326
        suit(u,0,1.075,.165,.27,.42,'ivory')
        suit(u,0,1.21,.18,.29,.145,'uv')
        suit(u,.02,.815,.16,.23,.16,'ink')
        suit(a*.239,0,1.58,.075,.19,.19,'steel')
    suit(0,0,1.055,.49,.33,.57,'ivory')
    suit(0,0,1.365,.39,.33,.12,'ink')
    suit(0,0,1.61,.45,.43,.42,'ivory')
    suit(0,.176,1.605,.46,.14,.245,'glass')
    suit(0,-.214,1.066,.39,.21,.49,'base')
    suit(0,-.31,1.09,.31,.06,.36,'uv')
    suit(0,-.35,1.18,.19,.025,.045,'ice')
g('South Entry')
for i in range(6):
    y=-2.75+i*.5
    h=(i+1)/6
    b(16.5,y,h/2,5,.5,h,'base')
    for t in (-.12,0,.12):
        b(16.5,y+t,h,4.87,.045,.02,'steel')
    b(16.5,y-.223,h,5,.05,.025,'gold')
for x in (14.1,18.9):
    for i in (0,3,5):
        b(x,-2.75+i*.5,(i+1)/6+.46,.09,.09,.92,'steel')
    rail((x,-2.95,1.02),(x,-.05,1.987),.095,'gold')
