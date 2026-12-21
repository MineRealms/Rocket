for i in range(4):
    def P(*a): B(i,*a)
    def T(x,y,z,t,h,m): S((i+2)%4,-x,-y,z,t,h,m)
    g('KEPLER Transfer Core %02d'%(i+1))
    P(0,89.8,-9.5,44,.4,5,'ink')
    P(0,81.2,-9.5,28,.4,5,'base')
    P(0,88.65,19.2,2.5,.5,62.4,'ink')
    for z,h in [(9.5,33),(40,18)]:
        P(0,86.35,z,2.5,.5,h,'base')
    for y,d in [(83.55,5.1),(89.45,1.1)]:
        P(0,y,-6.5,2.5,d,1,'base')
    for a in (-1,1):
        P(a,87.5,19.2,.5,1.8,62.4,'steel')
        P(.64*a,88.22,19,.13,.16,62,'gold')
        P(21.8*a,85.5,-9.5,.4,8.2,5,'base')
        P(21*a,81.2,-9.5,2,.4,5,'base')
        P(11.625*a,85.5,-6.5,20.75,9,1,'base')
        P(10*a,84,-7.12,15,.35,.24,'white')
        P(17*a,81.5,-7.35,6,.25,.7,'uv')
        T(17*a,81.65,-7.35,'AIRLOCK  /  %02d'%(i+1),.31,'white') if False else S(i,17*a,81.65,-7.35,'AIRLOCK  /  %02d'%(i+1),.31,'white')
        for z in (-12,26,49):
            P(a,86.53,z+.65,.22,.2,1.3,'ice')
        x=16*a
        P(x,85.8,9,9,8.4,30,'ink')
        for j in (-1,1):
            P(x+j*4.1,81.3,9,.55,.6,30,'ivory')
            P(x+j*3.6,90.16,9,.38,.32,30,'steel')
        for k in range(-6,24):
            for j in range(-3,3):
                G(i,x+j,81,k,'coil' if j in (-3,2) else
                  ('uvh' if a>0 else 'zpm') if k%5 else 'frame')
        for k in range(-6,24,5):
            P(x,90.3,k+.5,9,.6,1,'uv' if k==9 else 'base')
            R(i,(x-4,90.38,k+1),(x+4,90.38,k+5),.32,'steel')
        S(i,x,90.63,9.5,'UV / 08' if a>0 else 'ZPM / 07',.6,'ivory')
        x=6.2*a
        C(i,x,85.5,9,3.55,30,'steel','Z',8)
        for z in (-5,1,9,17,23):
            C(i,x,85.5,z,3.85,1.4,'uv' if z==9 else 'base','Z',8)
        for j in (-1,1):
            P(x+j*2.4,88.5,9,.45,.55,30,'copper')
    for k in range(183):
        P(0,88.13,-11.8+k/3,1.32,.16,.105,'steel',.012)
    for z in (-7,31):
        P(0,86.02,z+.6,2.5,.18,1.2,'uv')
        T(0,85.91,z+.6,'LIFT  %02d'%(i+1),.42,'white')

    g('KEPLER Logistics Hall %02d'%(i+1))
    for x in range(-56,57,16):
        P(x,76,43.25,1.4,36,1.5,'base')
        P(x,75,34.25,1.6,2,16.5,'ink')
        for j in (-1,1):
            P(x+j*.75,75,34.25,.35,2.3,16.5,'ivory')
            R(i,(x,75,39),(x,75+j*5,42.8),.65,'steel')
        for z in (26.7,31,39):
            P(x,75,z,2.1,2.5,1,'uv' if z==31 else 'base')
        C(i,x,76.45,34.25,.38,16.5,'steel','Z',8)
        for z in (28,35,41):
            C(i,x,76.45,z,.48,.5,'teal','Z',8)
    for x in range(-48,49,16):
        for y,m in [(68,'ice'),(80,'white'),(90,'white')]:
            P(x,y,43.4,14.6,1.3,1.2,'ink')
            P(x,y,42.72,12,.55,.16,m)
        if not x: continue
        for j in range(-4,4):
            for k in range(6):
                G(i,x+j,92,26+k,'frame' if j in (-4,3) else
                  'vent' if k==0 else 'zpm' if k<4 else 'power')
        P(x,93.5,29,8,1,6,'base')
        for z in (27,30,32):
            P(x,91.85,z,8.4,.4,.24,'steel')
        P(x,92.5,33,9,2,2,'ink')
        P(x,91.43,33,.18,.14,1.8,'amber') if False else P(x-4.2,91.43,33,.18,.14,1.8,'amber')
        T(x,91.46,33,'ZPM   /   BAY %02d'%(abs(x)//16),.74,'ivory')
        for j in (-1,1):
            P(x+j*5,93,34,1,2,16,'ivory')
            P(x+j*5,91.9,31,.5,.2,6,'amber')
        for y in (85,89):
            P(x+3,y,26.45,2,.6,.9,'base')
        P(x+3,87,27,2.4,6,.32,'carbon')
        for j in (-1,1):
            P(x+3+j*1.2,87,27.12,.18,6,.48,'gold')
        for k in range(12):
            C(i,x+3,84.25+k*.5,27.22,.15,2.15,'steel','X',8)
        P(x+3,88,27.87,1.7,1.6,1,'uv')
        G(i,x-3,85,26,'control')
        P(x-2.5,85.5,27.16,1.4,1.2,.32,'ivory')
        P(x-2.5,85.85,27.68,1.3,.28,.75,'ink')
        P(x-2.5,85.69,27.7,1.1,.05,.49,'glass')
        P(x-2.5,85.65,27.51,.8,.035,.045,'ice')
