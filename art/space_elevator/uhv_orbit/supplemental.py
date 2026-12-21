g('KEPLER - Transit pressure seals')
for i,T in ((0,-17),(1,17)):
    B(i,T,49.925,-9.81,7.08,.22,4.52,'ink')
    B(i,T,50.035,-9.81,.24,.086,4.46,'black',.012)
    for a in (-1,1):
        B(i,T+a*3.205,50.015,-9.81,.65,.16,4.48,'carbon')
        B(i,T+a*3.34,50.125,-9.81,.32,.14,4.44,'steel')
        B(i,T+a*2.965,50.095,-9.81,.115,.105,4.43,'black',.012)

g('TITAN - Corner navigation outriggers')
for i in range(4):
    # One shared diagonal junction per quadrant
    B(i,81.5,81.5,33.68,2.14,2.14,2.52,'base',.09)
    B(i,81.5,81.5,34.97,2.31,2.31,.24,'steel')
    for a in (-1,1):
        U=a*81.5
        B(i,U,88.91,34.16,1.04,12.84,.94,'base',.06)
        B(i,U,88.94,34.68,.64,12.85,.17,'steel')
        B(i,a*83,95.77,34.46,14,1.14,1.02,'base',.065)
        B(i,a*83,95.77,35.025,13.84,.82,.16,'steel')
        B(i,a*86,95.77,35.23,5.24,.65,.37,'carbon')
        B(i,a*77.1,95.77,34.32,2.18,1.52,1.58,'ink')
        B(i,U,95.77,34.37,1.53,1.48,1.36,'ivory')
        B(i,a*89.64,95.77,34.5,.76,1.23,1.13,'uv')
        R(i,(U,85.1,34.13),(a*89.43,95.61,34.42),.43,'steel')
        R(i,(U,89.7,34.06),(a*85.98,95.54,34.34),.28,'carbon')
        for v in (84,92.6):
            B(i,U,v,34.17,1.19,.55,1.18,'ivory')

def service_arm(i,t):
    g('KEPLER - Cryogenic service skids')
    B(i,t,73.5,46.025,6.45,5.38,.19,'ink')
    for x in range(-3,3):
        for v in range(71,76):
            G(i,t+x,v,46,('cold' if v==71 else
              'vent' if x in (-3,2) else 'robust'))
    for x in (-1,0):
        for v in (73,74,75):
            G(i,t+x,v,47,'power' if v==73 else 'uvh')
    for a in (-1,1):
        u=t+2*a
        for x in (-1,0):
            G(i,u+x,75,47,'control' if x==-1 else 'cold')
        for v in (71.96,74.02):
            B(i,u,v,47.21,1.62,.45,.47,'base')
            C(i,u,v,47.82,.805,.23,'steel','Y',12)
        C(i,u,73,47.82,.745,3.22,'foil','Y',12)
        for v in (71.35,74.65):
            C(i,u,v,47.82,.68,.23,'ivory','Y',12)
        C(i,u,71.12,47.82,.31,.32,'base','Y',8)
        B(i,u,70.78,47.82,.23,.57,.23,'copper')
        B(i,u,74.92,47.82,.36,.4,.36,'copper')
    B(i,t,70.55,47.82,4.24,.24,.24,'copper')
    B(i,t,71.82,47.82,.27,2.56,.27,'copper')

    g('TITAN - Articulated module handlers')
    C(i,t,74.55,48.15,1.26,.36,'steel','Z',12)
    B(i,t,74.55,48.58,1.83,1.64,.63,'base')
    joints=((74.55,48.87),(79,53.24),(91.95,49.16))
    for k,(v,h) in enumerate(joints):
        C(i,t,v,h,.66 if k<2 else .5,2.06,'uv','X',12)
        for a in (-1,1):
            C(i,t+a*1.065,v,h,.35,.15,'steel','X',8)
    for k,n in ((0,3),(1,6)):
        v,h=joints[k]
        V,H=joints[k+1]
        def p(j,a,z):
            return (t+a,v+(V-v)*j/n,h+(H-h)*j/n+z)
        for a in (-.69,.69):
            for z in (-.43,.43):
                R(i,p(0,a,z),p(n,a,z),.23,'ivory')
            for j in range(n):
                z=.43*(-1)**j
                R(i,p(j,a,z),p(j+1,a,-z),.145,'steel')
        for j in range(n+1):
            R(i,p(j,-.69,.4),p(j,.69,.4),.15,'base')
        for j in range(n):
            R(i,p(j,-.68,-.39),p(j+1,.68,-.39),.14,'carbon')
    R(i,(t,75.15,48.57),(t,81.8,52.29),.39,'carbon')
    B(i,t,92,48.18,1.21,1.14,1.62,'base')
    B(i,t,92,46.98,.83,.76,1.14,'steel')
    B(i,t,92,46.35,2.16,1.38,.35,'gold')
    for a in (-1,1):
        B(i,t+a*.92,92,46.06,.31,1.09,.57,'ink')

for i in range(4):
    for t in (-56,56):
        service_arm(i,t)
