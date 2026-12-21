from functools import partial

def D(t,z,w=0):
    return (t+w,t-w,z)

for i in range(4):
    P=partial(B,i)
    L=partial(R,i)
    g('Kepler axial compression columns')
    P(18,18,37,4,4,146,'base')
    P(20.25,18,37,.65,3.5,145.8,'steel')
    P(18,15.86,37,3.6,.42,145.6,'ink')
    for k in range(10):
        h=-36+14*k
        for z in range(h+1,h+13):
            for u in (17,18):
                G(i,u,20,z,'uvh' if z==h+7 else 'robust' if k%3 else 'zpm')
        P(20.65,18,h+7,.35,2.35,11.7,'ivory' if k>=7 else 'carbon')
        P(20.9,18,h+7,.19,.46,10.9,'uv' if k>=7 else 'steel')
    for k in range(11):
        h=-35.5+14*k
        P(18,18,h,6.1,6.3,1.24,'steel')
        P(18,18,h,6.42,6.62,.62,'uv' if k%3==1 else 'ink')
    P(18,18,-35,5.6,5.8,1.94,'base')

    g('Kepler shaft transverse bracing')
    for z in (13.5,32,50.5,69,87.5,106):
        P(0,18,z,36,2.65,1.95,'base')
        P(0,19.4,z,31,.42,.86,'steel')
        if z<106:
            L((-16,17.25,z),(16,17.25,z+18.5),1.22,'steel')
            L((16,18.75,z),(-16,18.75,z+18.5),1.22,'carbon')
            P(0,18,z+9.25,2.6,3.3,2.45,'uv')
    for z in (49,64):
        P(18,22,z,4.6,7,3.4,'steel')
        L((18,19,z-7),(18,25,z),2.3,'base')

    g('Titan ventral transfer girders')
    P(20,20,-22,8,8,12,'base')
    for z in (-27,-18):
        P(20,20,z,8.5,8.5,1.5,'steel')
    L(D(20,-22),D(75,21),3.6,'base')
    for t in range(21,75):
        z=round(-21+(t-21)*43/54)
        for a,b0 in ((0,0),(1,0),(0,1)):
            G(i,t+a,t+b0,z,'steel' if t%9==3 else 'robust' if a+b0 else 'uvh')
    for w in (-3.35,3.35):
        L(D(20,-21,w),D(75,22,w),2.05,'base')
        L(D(20,-28,w),D(75,14,w),1.85,'steel')
        for j in range(6):
            t=21+9*j
            z=-20+7*j
            L(D(t,z,w),D(t,z-8,w),1.32,'carbon')
            L(D(t,z-8,w),D(t+9,z+7,w),1.18,'steel')
            if j in (0,3,5):
                L(D(t,z,w),D(t+4,z+3.11,w),2.32,'uv')
    for j in range(7):
        t=21+9*j
        z=-20+7*j
        for h in (z,z-8):
            L(D(t,h,-3.5),D(t,h,3.5),1.58,'base')
        if j<6:
            w=3.35*(-1)**j
            L(D(t,z-8,w),D(t+9,z-1,-w),1.08,'carbon')
    P(75,75,19,9,9,9.8,'base')
    P(75,75,22.7,14,14,2.6,'steel')
    P(75,75,16,10,10,1.7,'uv')

    g('Titan stepped corner buttresses')
    L(D(75,23),D(58,68),4.2,'base')
    P(80,80,22,8,8,3.9,'base')
    P(81.5,81.5,34.5,6,6,23,'carbon')
    for a in (-1,1):
        w=2.3*a
        L(D(81,23,w),D(81,44,w),2.1,'steel')
        L(D(81,44,w),D(69.5,56,w),2.5,'ivory')
        L(D(69.5,56,w),D(69.5,66,w),2.3,'base')
        L(D(69.5,66,w),D(58,68,w),2.5,'steel')
    for z in (25,42.5):
        P(81.5,81.5,z,7.4,7.4,2.6,'uv')
    P(81,84.65,34,4.1,.6,13,'ivory')
    P(84.65,81,34,.6,4.1,13,'ivory')
    L(D(81,44),D(69,56),4.4,'base')
    P(69,69,61,5.8,5.8,12,'ivory')
    P(69,69,57,6.4,6.4,2.7,'uv')

    g('Kepler electromagnetic crown')
    for z,d,h,m in ((72,10,8,'base'),(80,9,9,'ivory'),
                    (87,9.4,5,'uv'),(96,7.8,13,'ivory'),
                    (105,7,6,'carbon')):
        P(18,18,z,d,d,h,m)
    P(18,22.1,96,6.6,.65,9,'ink')
    S(i,18,22.45,96,'K-0'+str(i+1),1.78,'white')
    P(18,22.48,93,4.7,.16,.31,'ice')
    P(22.15,18,96,.8,4,10,'uv')
    L(D(18,104),D(4.4,117),4.9,'ivory')
    L(D(16,106),D(10,112),5.3,'uv')
    L(D(18,89),D(4.4,116),2.6,'steel')
    P(4.4,4.4,116,4,4,4,'base')

    g('Kepler counterweight trunk')
    P(4.35,4.35,141,1.3,1.3,48,'ivory')
    for z in (117,141):
        for j in range(4):
            h=z+6*j
            a=4.35*(-1)**j
            L((a,4.35,h),(-a,4.35,h+6),.74,'steel')
            P(0,4.35,h,8.8,1.05,.82,'carbon')
        P(0,4.35,z+.65,9.9,1.62,2,'uv')
    P(0,4.35,164.2,9.96,1.3,1.6,'steel')
