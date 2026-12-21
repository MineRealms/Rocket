g('TITAN | Pier transition shoes')
for i in range(4):
    for h,w,d,m in [(56.65,7,1.3,'steel'),(57.95,8.6,1.3,'base'),
                    (58.8,8.1,.4,'uv'),(59.45,7.6,.9,'ink')]:
        B(i,69.5,69.5,h,w,w,d,m,.09)
    C(i,69.5,69.5,60,3.8,1.5,'steel','Z',12)
    for x in (-1,1):
        for y in (-1,1):
            C(i,69.5+x*3.48,69.5+y*3.48,59.15,.36,.72,'steel','Z',8)

def mix(p,q,t):
    return tuple(a+(b-a)*t for a,b in zip(p,q))

def shift(p,x,y):
    return (p[0]+x,p[1]+y,p[2])

a0=r0=p0=69.5
z0=60
for k,(z,a,r) in enumerate(((100,48,74),(149,41,67),(196,38,59))):
    p=(a+r)/2
    g('TITAN | Raking pylons %02d'%(k+1))
    for i in range(4):
        P=(p0,p0,z0)
        Q=(p,p,z)
        R(i,P,Q,5.9,'base')
        for x,y in ((2.13,2.13),(-2.13,-2.13)):
            R(i,shift(P,x,y),shift(Q,x,y),2.75,'ivory')
        for t in (.19,.77):
            A=mix(P,Q,t)
            D=mix(P,Q,t+.075)
            R(i,A,D,6.65,'steel')
            R(i,shift(A,2.35,2.35),shift(D,2.35,2.35),2.95,'uv')
        for j in (-1,1):
            A=(j*p0,p0,z0)
            D=(j*a,r,z)
            R(i,A,D,3.85,'steel')
            R(i,shift(A,0,1.38),shift(D,0,1.38),1.95,'ivory')
            H=(j*a0,r0,z0+1) if k else mix(A,D,.27)
            T=(j*(a-18),r,z-1.6)
            R(i,H,T,2.75,'base')
            R(i,shift(H,0,1.1),shift(T,0,1.1),1.15,'steel')
            R(i,mix(H,T,.57),mix(A,D,.69),1.54,'base')
            R(i,mix(H,T,.81),T,3.18,'ivory')
            if k:
                R(i,H,mix(A,D,.48),1.82,'steel')

    g('TITAN | Octagonal transfer belt %02d'%(k+1))
    for i in range(4):
        for dz,w,m in ((-3.25,3.1,'base'),(0,3.65,'ink'),(3.12,2.85,'ivory')):
            B(i,0,r,z+dz,2*a+.35,w+1.6,w,m,.09)
            R(i,(a,r,z+dz),(r,a,z+dz),w+.18,m)
        for u in range(-a+3,a-2,2):
            B(i,u,r+2.72,z,.27,.68,3.74,'steel',.035)
        for j in (-1,1):
            B(i,j*(a-12),r+2.48,z+3.1,18,.62,1.79,'steel')
            B(i,j*(a-12),r+2.84,z+3.1,15,.16,.28,'ice')
            B(i,j*a,r,z,5.25,6.8,10.7,'base',.18)
            B(i,j*a,r+3.54,z,4.55,.65,9.5,'ivory',.12)
            B(i,j*a,r+3.93,z+1.35,4.64,.25,2.2,'uv')
            for d in (-1,0,1):
                B(i,j*a+d*1.24,r+4.09,z-2.4,.67,.15,1.48,'ink')
            B(i,j*a,r+3.97,z+3.82,3.25,.25,.38,'amber')
            C(i,j*a,r,z+5.64,1.74,.72,'steel','Z',12)
            C(i,j*a,r,z+6.11,.48,.4,'red')
        for t in range(10):
            A=mix((a,r,z),(r,a,z),(t+.07)/10)
            D=mix((a,r,z),(r,a,z),(t+.93)/10)
            R(i,shift(A,1.25,1.25),shift(D,1.25,1.25),1.3,
              'uv' if t in (2,7) else 'steel')
        C(i,p,p,z,4.62,10.3,'base','Z',8)
        for dz in (-4.65,4.65):
            C(i,p,p,z+dz,4.93,1.04,'steel','Z',8)
        C(i,p,p,z,4.78,2.15,'uv','Z',8)
        if k==2:
            C(i,p,p,z+5.55,3.9,.8,'ivory','Z',8)
            C(i,p,p,z+6.2,1.18,.54,'red')
        w=25 if k==2 else 13
        B(i,0,r+3.18,z,w,.73,5.12,'uv' if k==2 else 'base',.12)
        S(i,0,r+3.57,z,'TITAN   /   UHV' if k==2 else 'T  /  0%d'%(k+1),
          2.28 if k==2 else 1.95,'ivory')

    g('TITAN | Service galleries %02d'%(k+1))
    for i in range(4):
        B(i,0,r+3.96,z-4.38,2*a-5,3.63,.37,'steel')
        B(i,0,r+5.77,z-4.27,2*a-5,.22,.52,'gold')
        for dz in (-3.54,-2.88):
            B(i,0,r+5.65,z+dz,2*a-5,.13,.13,'steel',.015)
        for u in range(-a+3,a-2,5):
            B(i,u,r+5.65,z-3.57,.14,.16,1.56,'steel')
            R(i,(u,r+1.48,z-6.73),(u,r+5.39,z-4.53),.38,'base')
            B(i,u,r+1.48,z-5.48,.65,.76,2.95,'base')
            B(i,u,r+5.94,z-4.24,1.05,.16,.23,'amber')
    a0,r0,p0,z0=a,r,p,z
