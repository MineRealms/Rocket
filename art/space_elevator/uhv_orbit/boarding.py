g('Kepler Lower Guideway')
for i in range(4):
    for h in range(-99,15,28):
        B(i,1,25,h,50,2,2,'base')
        for z in (-1,1):
            B(i,1,25,h+z,50,2.1,.18,'steel')
        for a in (-1,1):
            for x in (11.5,17):
                B(i,a*x,21.5,h,1.8,5.2,1.8,'base')
                R(i,(a*x,19,h-4),(a*x,24.6,h),.65,'steel')
            R(i,(a*17,19,h),(a*22.5,25,h),.85,'carbon')
            B(i,a*17,27,h,13,2.2,1.6,'ink')
            for x in (11.5,22.5):
                B(i,a*x,28.9,h,2,2.3,2.4,'base')
                B(i,a*x,29.7,h,1.65,.58,2.8,'uv')
                for k in (-1,1):
                    R(i,(a*x,26,h),(a*x,29.8,h+5*k),.42,'steel')
    for u in (-23,-12,11,22):
        x=u+.5
        B(i,x,30.23,-44.5,1,.46,119,'base')
        B(i,x,30.62,-44.5,.73,.34,119,'copper')
        B(i,x,30.87,-44.5,.54,.19,119,'steel')
        for a in (-1,1):
            B(i,x+a*.41,30.61,-44.5,.13,.32,119,'ink')
        for h in range(-103,15,7):
            B(i,x,29.85,h,1.28,.34,1.6,'carbon')
            B(i,x,30.974,h,.12,.016,1.1,'ice',.003)

g('Kepler Transfer Concourse')
for i in range(4):
    for u in range(-22,22):
        for v in range(81,90):
            if -2<=u<2 and 85<=v<89: continue
            G(i,u,v,-13,'deck')
    for v in (81.6,89.5):
        B(i,0,v,-13.45,44,.8,.93,'base')
    for a in (-1,1):
        B(i,a*12,89.8,-11.47,20,.36,1.06,'ivory')
        B(i,a*12,89.8,-10.9,20,.42,.1,'steel')
        B(i,a*12,89.59,-11.22,19.8,.05,.1,'ice')

for i,T,Z,num in LANES:
    cargo=int(num)%2==0
    light='amber' if cargo else 'ice'
    paint='gold' if cargo else 'teal'
    tag=('C' if cargo else 'P')+str(num).zfill(2)
    def D(x,y,z,w,d,h,m):
        B(i,T+x,y,z,w,d,h,m,min(.025,w*.2,d*.2,h*.2))
    g('Transfer '+tag)
    for u in range(T-4,T+4):
        for v in range(50,81):
            G(i,u,v,-13,'deck' if abs(u+.5-T)<3 else 'robust')
    D(0,65.5,-5.64,8,31,.52,'ivory')
    for a in (-1,1):
        D(a*3.48,65.5,-13.49,.86,31,1,'base')
        D(a*3.78,65.5,-11.43,.44,31,1.14,'ivory')
        D(a*3.83,65.5,-9.12,.14,30.8,3.5,'glass')
        D(a*3.73,65.5,-6.62,.54,31,1.52,'base')
        D(a*3.49,65.5,-10.84,.26,31,.16,'steel')
        D(a*3.54,65.5,-11.66,.08,30.9,.12,light)
        D(a*2.88,65.5,-5.99,.48,31,.2,'ink')
        D(a*2.88,65.5,-6.11,.22,30.85,.06,'white')
        D(a*2.36,65.5,-11.985,.1,30.8,.03,paint)
        for y in (54,59,64,69,74,78):
            R(i,(T+a*.32,y,-11.996),(T+a*1.04,y+.76,-11.996),.085,light)
        for y in (51,56,61,66,71,76,80):
            D(a*3.68,y,-8.97,.78,.42,6.12,'ivory')
            D(a*3.26,y,-9.05,.1,.24,3.4,'base')
            D(a*3.2,y,-10.38,.04,.18,.48,light)
            R(i,(T+a*3.55,y,-7.65),(T+a*2.2,y,-6.12),.34,'steel')
            D(a*1.62,y,-6.19,3.25,.42,.3,'ivory')
    for y in (50.55,79.45):
        D(0,y,-6.78,8,1.08,1.8,'carbon')
        D(0,y+.56,-6.76,6.2,.09,1.32,'ink')
        D(0,y+.62,-7.46,6.1,.08,.105,light)
        S(i,T,y+.625,-6.69,tag+'   /   '+('FREIGHT' if cargo else 'TRANSIT'),.63,'white')
        for a in (-1,1):
            D(a*3.52,y,-9.8,1.04,1.08,4.4,'base')
            D(a*3.47,y+.57,-9.8,.72,.12,4.34,'ivory')
            D(a*3.08,y+.65,-9.8,.09,.08,4.24,light)
            for z in (-11.55,-8.14):
                D(a*3.48,y+.65,z,.65,.1,.42,'uv')
            D(a*2.94,y,-9.81,.13,.54,4.38,'steel')
        D(0,y,-11.98,5.8,.52,.04,'steel')
    for a in (-1,1):
        x=T+(2 if a>0 else -3)
        for h,m in ((-12,'robust'),(-11,'control')):
            G(i,x,52,h,m)
        D(a*2.5,53.035,-10.46,.76,.08,.54,'ink')
        D(a*2.5,53.083,-10.42,.55,.024,.22,light)
    if Z<-40:
        for a in (-1,1):
            D(a*1.46,50.28,-9.81,2.918,.44,4.38,'ivory')
            D(a*1.46,50.52,-9.8,2.86,.06,.42,'uv')
            D(a*.12,50.56,-9.81,.12,.05,4.22,'red')
