g('UHV GT Induction Wells')
for X in (-58,58):
    for Y in (-58,58):
        for x in range(31):
            for y in range(31):
                ex=x in (0,30)
                ey=y in (0,30)
                edge=ex or ey
                corner=ex and ey
                motor=x in (9,21) and y in (9,21)
                for h in range(20):
                    m=None
                    if h==0 and (edge or x in (9,21) or y==15):
                        m='gt_robust' if edge else 'gt_power'
                    elif corner:
                        m='gt_robust' if h%5==0 else 'gt_frame'
                    elif h==19 and edge:
                        m='gt_power' if (x+y)%5==0 else 'gt_frame'
                    elif h in (1,2) and edge and not (y==0 and 13<=x<=17):
                        m='gt_robust' if h==1 else 'gt_frame'
                    elif motor and 1<=h<=7:
                        m='gt_drive'
                    if (x,y,h)==(15,0,1):
                        m='gt_control'
                    if m:
                        tile(X-15+x,Y-15+y,8+h,m)

        A,D=X+.5,Y+.5
        for p in (-1,1):
            for q in (-1,1):
                x,y=A+6*p,D+6*q
                for z,w,t,m in [(16.22,3.5,.44,'base'),(16.56,3,.24,'steel'),
                                (21.8,1.5,10.2,'ink'),(27.17,3.6,.54,'steel')]:
                    b(x,y,z,w,w,t,m)
                for j in range(6):
                    z=17.28+j*1.6
                    for dz,r,t,m in [(-.46,1.56,.18,'steel'),(0,1.42,.72,'copper'),
                                     (.46,1.56,.18,'steel'),(.63,1.24,.12,'ice')]:
                        c(x,y,z+dz,r,t,m,n=24)
                for k in (-1,1):
                    b(x+1.68*k,y,21.8,.22,.52,10.2,'ivory')
                    u=x+k*.85
                    v=y+q*2.05
                    c(u,v,21.75,.16,10.5,'steel')
                    for z in (17,20.2,23.4,26.6):
                        c(u,v,z,.235,.28,'teal')
                        b(u,v-q*.46,z,.25,.8,.18,'base')
                    c(u,v-q*.76,16.51,.16,1.84,'steel','Y')
                b(x,y-q*1.79,19.55,1.5,.34,2.35,'base')
                b(x,y-q*1.98,19.85,1.16,.07,.88,'glass')
                for k in range(4):
                    b(x-.42+.28*k,y-q*2.03,19.83,.105,.045,.56,'ice' if k<3 else 'amber')
                for k in (-1,1):
                    rail((A+15*p,D+15*q,12.1),
                         (A+(15-5*(k==1))*p,D+(15-5*(k==-1))*q,26.95),.42,'steel')
                b(A+15*p,D+15*q,11.48,1.25,1.25,.9,'gold')
                b(A+15*p,D+15*q,11.5,1.29,1.29,.28,'black')
                b(x,y+4.75*q,27.7,3.25,11.8,.52,'base')
                for k in (-1,0,1):
                    u=x+k*.88
                    b(u,y+5*q,28.48,.54,12,.72,'copper')
                    b(u,y+5*q,28.91,.61,12.04,.12,'steel')
                    for l in (0,5,10):
                        b(u,y+l*q,29.48,.72,.66,.98,'ivory')
                        b(u,y+l*q,29.3,.79,.73,.18,'uv')
                for l in (2,8):
                    b(x,y+l*q,28.51,3.38,.36,1.12,'ink')
                    b(x,y+l*q,29.18,3.4,.38,.18,'gold')
        s(A,Y-15.035,10.47,'UHV  /  LINEAR DRIVE',.32,'ivory')

g('Service Shaft Access')
for i in range(4):
    _su=-8+(.5,-.5,-.5,.5)[i]
    _sv=86+(.5,.5,-.5,-.5)[i]
    for k in (-1,1):
        u=_su+k*.394
        B(i,u,_sv+.431,16.5,.078,.112,32.98,'steel',.012)
        for h in range(1,33,3):
            B(i,u,_sv+.445,h,.146,.1,.26,'ink',.008)
    for j in range(132):
        B(i,_su,_sv+.359,(j+.5)/4,.784,.076,.065,'gold',.012)
