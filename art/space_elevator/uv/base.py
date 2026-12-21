g('01 Foundation')
for i in range(33):
    for j in range(33):
        a,d=min(i,32-i),min(j,32-j)
        m='deck'
        if min(a,d)==0:
            m='armor'
        elif a==13 or d==13:
            m='case'
        elif a==12 or d==12:
            m='armor'
        tile(i,j,0,m)

def facade(f):
    face='SENW'[f]
    def P(u,y,z):
        for _ in range(f):
            u,y=33-y,u
        return (u,y,z)
    def B(u,z,w,h,m,d=0,t=.12):
        b(*P(u,-d,z),*((t,w) if f%2 else (w,t)),h,m,min(.035,w/5,h/5,t/5))
    def R(u,z,q,a,w,m,d=.12):
        rail(P(u,-d,z),P(q,-d,a),w,m)
    def C(u,z,r,t,m,d=.13):
        c(*P(u,-d,z),r,t,m,'X' if f%2 else 'Y',16)
    def S(u,z,text,size,m,d=.19):
        s(*P(u,-d,z),text,size,m,face)

    g('02 Hull '+face)
    L=14 if not f else 15
    for i in range(32):
        a=min(i,32-i)
        for k in range(1,6):
            if L<=i<33-L and k<=3:
                continue
            m='case'
            if k==1 or a<2 or a==12:
                m='armor'
            if k==5:
                m='case' if a>1 else 'armor'
            if 2<=a<=11 and k in (2,3):
                p=(a-2)%5
                m=(('power','case','port','case','vent'),
                   ('vent','case','port','case','power'))[k-2][p]
            if not f and i==13 and k==1:
                m='control'
            x,y,z=P(i+.5,.5,k)
            tile(int(x),int(y),z,m)

    g('03 Gate '+face)
    B(16.5,5,7.8,1.94,'ink',.035,.18)
    B(16.5,5.72,7.65,.38,'uv',.135,.16)
    B(16.5,4.25,7.4,.35,'steel',.12,.22)
    B(16.5,4.18,33-2*L-.32,.085,'white',.245,.055)
    B(16.5,4.98,5.45,.96,'base',.14,.12)
    S(16.5,5.02,('ASCENT  /  01','EAST  /  02','NORTH  /  03','WEST  /  04')[f],.49,'ivory',.215)
    for e in (-1,1):
        u=16.5+e*(16.5-L+.12)
        B(u,2.5,.23,3,'ink',.045,.16)
        B(u,2.66,.085,2.44,'steel',.14,.08)
        B(u,3.66,.095,.46,'ice',.19,.045)
        for k in range(3):
            x=16.5+e*(2.96+.255*k)
            R(x-.1,4.7,x+.1,5.28,.115,'gold',.19)
        B(16.5+3.68*e,5.68,.16,.42,'amber',.24,.065)
    if not f:
        B(13.45,2.19,.84,.16,'black',.06,.15)
        S(13.45,2.19,'CTRL',.13,'ice',.145)

    for e in (0,1):
        def U(x):
            return 33-x if e else x
        g('04 Buttresses '+face)
        for x,w in ((.91,1.76),(12.46,.86)):
            u=U(x)
            B(u,3.35,w*.84,5.25,'ink',.025,.17)
            B(u,3.5,w*.62,4.55,'steel',.11,.15)
            B(u,3.46,w*.46,3.45,'uv',.2,.12)
            B(u,1.05,w,.9,'base',.1,.32)
            B(u,1.67,w*.85,.36,'steel',.13,.25)
            B(u,5.58,w,.77,'ivory',.13,.27)
            B(u,4.68,w*.19,.66,'black',.275,.055)
            B(u,4.68,w*.085,.49,'ice',.31,.035)
            B(u,1.56,w*.65,.095,'gold',.27,.05)

        g('05 GT Interfaces '+face)
        B(U(7),1.43,10,.72,'ink',.02,.12)
        B(U(7),4.29,10,.55,'base',.035,.15)
        for z,mat in ((1.48,'steel'),(4.26,'copper')):
            R(U(2.08),z,U(11.92),z,.135,mat,.155)
        for x in (2.2,4.5,6.8,7.2,9.5,11.8):
            for z in (1.48,4.26):
                B(U(x),z,.155,.28,'base',.16,.22)
                B(U(x),z,.075,.2,'steel',.28,.035)
        for k in (0,5):
            u=U(4.5+k)
            B(u,5.16,4.84,1.24,'uv',.055,.17)
            B(u,5.32,4.57,.88,'ivory' if not k else 'steel',.15,.12)
            B(u,5.33,3.95,.57,'ink',.22,.075)
            for j in range(3):
                B(u,5.14+.18*j,3.74,.075,'base',.28,.085)
            B(U(2.46+k),4.77,.39,.09,'amber',.16,.05)
            B(U(6.2+k),4.77,.81,.09,'ice',.16,.05)
            R(u,1.5,u,2.48,.15,'steel',.19)
            C(u,2.5,.29,.18,'ink',.12)
            C(u,2.5,.215,.135,'steel',.24)
            C(u,2.5,.145,.055,'teal',.33)
            C(u,2.5,.073,.035,'ice',.37)
            B(u,1.93,.31,.17,'gold',.2,.21)
            R(U(2.5+k),4.25,U(2.5+k),3.63,.105,'copper',.155)
            C(U(2.5+k),3.62,.17,.18,'base',.14)
            C(U(2.5+k),3.62,.095,.08,'copper',.26)

        g('06 Parapet '+face)
        B(U(6.7),7,11.4,2,'base',-.47,.94)
        B(U(6.7),6.1,11.4,.19,'black',.035,.14)
        B(U(6.7),7.86,11.4,.25,'steel',-.36,1.02)
        B(U(6.7),7.05,11.15,1.39,'uv',.055,.16)
        if not e:
            B(5.22,7.02,7.58,1.52,'ink',.145,.13)
            S(5.22,7.05,'UV  01',1.32,'ivory',.225)
            for j in range(4):
                R(9.35+j*.61,6.46,9.83+j*.61,7.58,.24,'ivory',.165)
        else:
            for x in (3.68,8.38):
                B(U(x),7,4.34,1.27,'black',.145,.12)
                for j in range(5):
                    B(U(x),6.55+j*.22,4.12,.105,'steel',.23,.14)
            B(U(11.45),7,.54,1.24,'ink',.15,.13)
            B(U(11.45),7,.16,.87,'ice',.23,.06)
    b(*P(.5,.5,7),1,1,2,'uv',.06)

for f in range(4):
    facade(f)

g('07 Concourse')
for x in (5.5,11.5,21.5,27.5):
    for y in (5.5,11.5,21.5,27.5):
        b(x,y,3.5,.86,.86,5,'base',.075)
        for z,w,h,m in ((1.36,1.36,.72,'steel'),(1.82,1.1,.2,'gold'),
                        (5.38,1.12,.48,'uv'),(5.81,1.48,.38,'steel')):
            b(x,y,z,w,w,h,m,.045)
        for q in (-1,1):
            b(x,y+q*.44,3.58,.38,.08,2.84,'ink')
            b(x,y+q*.49,4.48,.12,.04,.65,'ice',.008)
for q in (13.32,19.68):
    for a in (6.8,26.2):
        b(q,a,1.012,.09,10.7,.024,'gold',.005)
        b(a,q,1.012,10.7,.09,.024,'gold',.005)
        b(q,a,5.72,.34,10.7,.36,'base')
        b(a,q,5.72,10.7,.34,.36,'base')
        for t in (-3,0,3):
            b(q,a+t,5.525,.12,1.38,.04,'white',.008)
            b(a+t,q,5.525,1.38,.12,.04,'white',.008)

g('08 Boarding Shaft')
for q in (-1,1):
    x=16.5+q*1.33
    b(x,3.55,5,.24,2.84,8,'ink')
    for y in (2.22,4.88):
        b(x,y,5,.32,.27,8,'steel')
        b(x-q*.17,y,5,.055,.18,7.77,'uv')
    for z in (1.4,3.8,6.2,8.6):
        b(x-q*.15,3.55,z,.14,2.7,.24,'base')
        b(x-q*.23,2.63,z,.055,.48,.105,'ice',.01)
        rail((x,2.35,z+.14),(x,4.74,min(z+2.25,8.94)),.13,'steel')
    u=16.5+q*.61
    b(u,4.42,5,.13,.16,8,'gold',.024)
    for z in (1.35,3.25,5.15,7.05,8.78):
        b((u+x)/2,4.49,z,.73,.19,.15,'steel')
        b(u,4.42,z,.19,.21,.15,'ink')
    b(u,4.32,8.72,.095,.065,.44,'amber',.012)
for j in range(25):
    z=1.24+j*.316
    c(16.5,4.34,z,.059,1.22,'steel','X',12)
    if j%5==4:
        c(16.5,4.34,z,.065,.54,'gold','X',12)

# 0..33 为方块占地边界；立面仅作浅浮雕外凸，井口及北向出口保持无横梁。
