def topside(kind):
    i=('assembly','extraction','mining').index(kind)
    g('Topside '+kind.title())
    W,D,P,L='ivory','ink','uv','ice'
    b(0,10,7.16,10.4,11,.32,D,.12)
    b(0,10,7.36,9.8,10.5,.24,'steel')
    b(0,10,7.51,8.6,9.6,.18,'base')
    for a in (-1,1):
        x=a*4.8
        b(x,10,7.6,.85,10,.78,W,.13)
        b(x,10,7.98,.52,8,.08,P)
        b(a*5.23,10,7.61,.045,4,.61,D)
        s(a*5.26,10,7.61,('A-01  ARM','E-02  GAS','M-03  ORE')[i],.38,'white','E' if a>0 else 'W')
        for y in (5.8,14.2):
            b(x,y,7.73,1,1.1,.8,P,.1)
            b(x,y,8.15,.62,.15,.06,L)
        if i==0:
            for y in (8,12):
                u=(a*3.35,y,8)
                v=(a*2.35,y,9.92)
                w=(a*.65,y,8.92)
                rail(u,v,1.05,W)
                rail(v,w,.82,W)
                for X,Y,Z in (u,v,w):
                    c(X,Y,Z,.59,1.22,D,'Y')
                    for t in (-1,1):
                        c(X,Y+t*.64,Z,.44,.1,P,'Y')
                        c(X,Y+t*.71,Z,.2,.06,'steel','Y')
                b(a*.57,y,8.42,.58,.76,.62,'gold')
    if i==0:
        b(0,10,7.85,3,7,.5,D)
        for x in (-1,1):
            b(x,10,8.12,.1,6,.05,L)
    elif i==1:
        for x in (-2.65,0,2.65):
            c(x,10,8.96,1.22,7.4,W,'Y',24)
            for a in (-1,1):
                for d in (2.5,3.55):
                    c(x,10+a*d,8.96,1.28,.32,P,'Y',24)
                c(x,10+a*3.78,8.96,.98,.25,D,'Y')
                c(x,10+a*3.95,8.96,.49,.18,'steel','Y')
            c(x,10,10.2,.12,6,L,'Y')
        for y in (5.8,14.2):
            c(0,y,8.96,.23,6,'copper','X')
    else:
        b(0,10,7.68,6,7,.2,'black')
        for j in range(5):
            r=2+j*.45
            z=7.95+j*.5
            m=(P,'base',W,W,'gold')[j]
            for a in (-1,1):
                b(a*r,10,z,.62,2*r+.6,.56,m)
                b(0,10+a*r,z,2*r-.6,.62,.56,m)
        for x in range(-3,4):
            rail((x,6.4,9.8),(x,13.6,9.8),.16,'steel')

def light_coordinates():
    return (
        ('Orbital Overview',(76,-94,51),(12,10,-10),35),
        ('Underside Approach',(44,-34,-33),(12,9,-6),32),
        ('Passenger Concourse',(4,-1.5,-8.4),(19,1,-7.9),25),
        ('North Industrial Crown',(31,48,21),(12.5,26,6.8),42)
    )

def industrial_shell(current,push):
    palette=dict(zip('blackened_machine_runners blue_observation_laminate brushed_titanium charcoal_seals cold_white_luminaires copper_traction_braid graphite_load_frame ivory_ceramic_armor safety_amber slate_grip_deck'.split(),'ink glass steel black white copper base ivory gold teal'.split()))
    vertices=[]
    for line in (A/'standard_modules'/('standard_'+current+'.obj')).read_text().splitlines():
        # Separate shell plates from the GT block faces while retaining the docking plane.
        if line.startswith('v '):
            x, z, y = map(float, line.split()[1:])

            if x == -6.5:
                x -= 0.02
            elif x == 6.5:
                x += 0.02

            if y == 17.0:
                y += 0.02

            if z == 0.0:
                z -= 0.02
            elif z == 7.0:
                z += 0.02

            vertices.append((x, y, z))
        if line.startswith('usemtl '): mt=palette[line.split()[1][3:]]
        if line.startswith('f '):
            pts=[vertices[int(i.split('/')[0])-1] for i in reversed(line.split()[1:])]
            push(current,pts,[tuple(range(len(pts)))],mt)
