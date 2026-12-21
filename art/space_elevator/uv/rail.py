X=[4.5,10.5,16.5,22.5,28.5]
D=(-1,1)
g('Linear Motor Guides')
for x in X:
    for d in D:
        y=16.5+4*d
        b(x,y,57,.54,1.46,96,'ink')
        for h in D:
            b(x+h*.31,y,57,.12,.54,96,'base')
            b(x+h*.395,y,57,.09,.26,96,'steel',.012)
            for a in D:
                b(x+h*.32,y+a*.49,57,.105,.19,96,'copper',.012)
        for i in range(12):
            z=13+i*8
            b(x,y+d*.74,z,.6,.16,7.83,'steel')
            b(x,y+d*.84,z+.65,.45,.08,5.96,'ivory')
            b(x,y+d*.84,z-3.1,.46,.09,1.28,'uv')
            b(x,y+d*.9,z-2.8,.24,.035,.11,'violet')
            b(x,y-d*.76,z,.57,.15,7.86,'base')
            for h in D:
                for a in D:
                    b(x+h*.325,y+a*.49,z-3.95,.14,.23,.09,'black',.006)
                b(x+h*.32,y-.69,z,.13,.1,7.8,'steel',.01)
                for k in range(4):
                    b(x+h*.36,y-.69,z-3.6+k*2,.11,.14,.26,'ink',.008)
    for i in range(6):
        z=17.35+16*i
        b(x,16.5,z,.74,6.55,.74,'base')
        for h in D:
            b(x,16.5,z+h*.39,.82,6.62,.12,'steel')
            rail((x,16.5,z),(x,16.5+h*3.28,z+3.1),.36,'base')
            b(x,16.5+h*5.88,z,.72,3.28,.82,'base')
            b(x,16.5+h*5.88,z+.43,.8,3.28,.14,'steel')

g('Outboard Load Frames')
for d in D:
    x=16.5+14*d
    for y in (9,16.5,24):
        b(x,y,57,1.18,1.36,96,'ink',.09)
        for h in D:
            b(x+h*.57,y,57,.23,1.52,96,'steel')
        for i in range(12):
            z=9+i*8
            b(x,y,z+4.1,1.47,1.22,6.94,'ivory',.105)
            b(x+d*.75,y,z+4,.12,.55,6.6,'base')
            b(x+d*.83,y,z+4.8,.055,.24,4.48,'uv')
            b(x,y,z+.52,1.79,1.84,1.04,'base',.09)
            b(x,y,z+.54,1.87,1.91,.49,'uv',.055)
            for a in (.1,.96):
                b(x,y,z+a,1.86,1.89,.14,'steel')
            b(x+d*.95,y,z+.54,.045,.77,.095,'violet')
            if y!=16.5:
                h=1 if y==24 else -1
                b(x,y+h*.7,z+4,.74,.17,6.78,'ivory')
                b(x,y+h*.8,z+2,.74,.07,1.82,'uv')
                b(x,y+h*.85,z+2.56,.45,.04,.09,'white')
        b(x,y,10,1.94,2.08,2,'base',.12)
        b(x,y,10.85,2.06,2.15,.28,'gold')
    for i in range(12):
        z=9.52+8*i
        b(x,16.5,z,.86,15,.51,'base')
        for h in D:
            y=16.5+7.5*h
            p,q=(y,16.5) if i%2 else (16.5,y)
            rail((x,p,z),(x,q,z+7.93),.72,'steel')
            rail((x+d*.34,p,z),(x+d*.34,q,z+7.93),.24,'ivory')
            b(x-d,16.5+4*h,z,2.23,1.12,.67,'base')
            rail((x,16.5+4*h,z+2.42),(x-2*d,16.5+4*h,z),.43,'steel')

g('Open Transverse Trusses')
for d in D:
    y=16.5+7.5*d
    for i in range(6):
        z=16.38+16*i
        for a in (0,1.95):
            b(16.5,y,z+a,28,.74,.45,'base',.055)
            b(16.5,y+d*.38,z+a,27.6,.09,.19,'steel')
        for x in X:
            b(x,y,z+.98,.74,.86,2.36,'steel')
            b(x,y+d*.47,z+.98,.85,.16,2.26,'ivory')
            b(x,y+d*.57,z+.54,.86,.07,.68,'uv')
            b(x,y+d*.62,z+.6,.47,.035,.09,'violet')
        for x in X[:-1]:
            for h in D:
                rail((x+3,y,z+.1),(x+3+2.9*h,y,z+1.87),.34,'ivory')
            b(x+3,y,z+.29,.8,.78,.74,'base')
            b(x+3,y+d*.42,z+.3,.48,.085,.19,'steel')
        for h in D:
            rail((16.5+14*h,y,z+.03),(16.5+12*h,y,z+1.95),.48,'steel')

def capsule(x,d,z,num,opened=False,cargo=None):
    y=0 if globals().get("EXPORT") else 16.5+4*d
    if cargo is None: cargo=d==1
    light='amber' if cargo else 'ice'
    paint='gold' if cargo else 'uv'
    face='N' if cargo else 'S'
    def B(u,v,w,l,t,r,m,f=.025):
        b(x+u,y+d*v,z+w,l,t,r,m,f)
    def T(u,v,w,text,size,m):
        s(x+u,y+d*v,z+w,text,size,m,face)
    g(('Freight ' if cargo else 'Passenger ')+num)
    B(0,0,-.27,4.91,4.94,.38,'ink',.075)
    B(0,0,-.49,4.45,4.5,.19,'base',.07)
    B(0,0,-.065,4.56,4.96,.13,'steel',.008)
    B(0,0,3.96,4.96,4.95,.44,'ivory',.085)
    B(0,0,4.23,4.47,4.54,.18,'base',.055)
    B(0,0,4.35,3.28,3.32,.12,'uv')
    B(0,0,4.425,2.92,3.04,.06,'steel')
    B(0,0,3.71,4.30,4.4,.08,'ink')
    for h in D:
        B(h*1.45,0,3.65,.13,3.89,.06,'white')
        B(h*1.91,0,4.36,.38,3.5,.12,'ink')
        for j in range(11):
            B(h*1.91,-1.5+j*.3,4.43,.36,.1,.045,'steel',.008)
        B(h*2.355,0,-.085,.18,4.92,.16,'base',.008)
        B(h*.88,-.11,.009,.045,4.06,.03,paint,.004)
        for a in D:
            B(h*2.22,a*2.16,1.885,.47,.57,3.87,'ivory',.075)
            B(h*2.22,a*2.18,.42,.49,.59,.7,paint)
            B(h*2.23,a*2.18,3.38,.5,.59,.52,'uv')
        B(h*2.22,0,.63,.35,4.32,1.3,'ivory')
        B(h*2.26,0,1.18,.36,4.3,.4,paint)
        B(h*2.23,0,2.37,.16,4.04,2,'base' if cargo else 'glass')
        B(h*2.24,0,3.55,.35,4.31,.43,'ivory')
        B(h*2.25,0,2.16,.36,.56,3.42,'ink')
        if cargo:
            for a in D:
                for k in (.67,1.53):
                    B(h*2.36,a*k,2.38,.16,.17,1.97,'steel')
        else:
            B(h*1.86,-.23,.275,.65,3.33,.56,'ink')
            for k in range(4):
                v=-1.45+k*.81
                B(h*1.78,v,.61,.73,.75,.21,'uv',.075)
                B(h*2.02,v,1.02,.2,.72,.83,'base',.08)
                B(h*2.01,v,1.45,.23,.63,.23,'ivory',.055)
            for a in D:
                c(x+h*1.39,y+a*1.72,z+1.84,.037,3.65,'steel')
        for w in (.37,3.4):
            B(h*2.33,0,w,.26,1.46,.67,'base')
            B(h*2.46,0,w,.17,1.19,.48,'steel')
            for a in D:
                B(h*2.51,a*.43,w,.12,.25,.62,'ink')
                B(h*2.45,a*.68,w,.18,.2,.31,'gold')
                c(x+h*2.45,y+d*a*.79,z+w,.074,.065,'steel','Y')
            B(h*2.47,0,w,.13,.45,.28,'copper')
        B(h*2.39,0,1.94,.18,.68,1.58,'uv')
        B(h*2.48,0,1.94,.04,.16,1.1,light)
    B(0,-2.27,1.85,4.18,.22,3.74,'steel' if cargo else 'glass')
    for w in (.57,3.4):
        B(0,-2.39,w,4.26,.16,.82,'ivory')
    B(0,-2.43,1.08,4.27,.11,.42,paint)
    B(0,-2.44,3.44,3.89,.1,.47,'ink')
    s(x,y-d*2.505,z+3.44,('CARGO  ' if cargo else 'UV  ')+num,.32,light,'S' if cargo else 'N')
    for h in D:
        if globals().get("EXPORT"): g("Vehicle")
        B(h*1.71,2.23,1.64,1.12,.35,3.3,'ivory')
        B(h*1.73,2.42,1.14,1.07,.1,.47,paint)
        B(h*1.73,2.42,2.15,.74,.1,1.27,'ink')
        T(h*1.73,2.484,2.24,num,.48,'white')
        B(h*1.73,2.485,1.76,.44,.035,.065,light)
        B(h*1.15,2.36,1.62,.14,.26,3.24,'ink')
        B(h*1.15,2.5,1.65,.055,.025,2.85,light)
        if globals().get("EXPORT"): g("Door Left" if h<0 else "Door Right")
        u=h*(1.7 if opened else .54)
        B(u,2.015,1.59,1.07,.15,3.18,'steel')
        B(u,2.1,1.63,.94,.06,2.93,'base' if cargo else 'ivory')
        B(u,2.145,2.1,.67,.05,1.25,'ink' if cargo else 'glass')
        B(u,2.15,1.13,.96,.05,.38,paint)
        if cargo:
            for w in (.51,2.78):
                B(u,2.2,w,.89,.12,.14,'steel')
            B(h*.15,2.25,1.48,.23,.16,.66,'gold')
    if globals().get("EXPORT"): g("Vehicle")
    B(0,2.29,3.48,4.32,.38,.59,'ink')
    B(0,2.49,3.82,4.35,.055,.17,'uv')
    B(0,2.48,3.21,2.22,.05,.065,light)
    T(0,2.5,3.5,('FREIGHT  //  ' if cargo else 'ASCENT  //  ')+num,.295,'white')
    B(0,2.43,-.09,2.24,.14,.15,'steel')
    B(0,2.49,-.28,3.95,.05,.12,paint)

for i,x in enumerate(X[:-1] if not globals().get("EXPORT", False) else []):
    capsule(x+3,-1,(9,19,9,36)[i],'%02d'%(2*i+1),i in (0,2))
    capsule(x+3,1,(9,26,47,63)[i],'%02d'%(2*i+2))
